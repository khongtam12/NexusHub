"""Hardened outbound HTTP client for Phase 6 OpenAPI & MCP integrations.

Enforces DNS resolution pinning, global-IP SSRF blocking (with an explicit
dev-only opt-in for localhost), no redirects, no environment proxies, strict
deadlines, and response body caps.
"""

from __future__ import annotations

import asyncio
import ipaddress
import json
import socket
import time
from dataclasses import dataclass
from typing import Any
from urllib.parse import urlsplit

import httpx

from app.config.settings import settings

DEFAULT_MAX_BYTES = 64 * 1024
SPEC_MAX_BYTES = 5 * 1024 * 1024
DEFAULT_TIMEOUT_SECONDS = 3.0
MAX_TIMEOUT_SECONDS = 5.0
_LOCALHOST_NAMES = frozenset({"localhost", "127.0.0.1", "::1", "host.docker.internal"})


class ExternalHttpError(Exception):
    """Structured internal error; never expose raw upstream details to customers."""

    def __init__(self, code: str, message: str = "") -> None:
        super().__init__(message or code)
        self.code = code
        self.message = message or code


@dataclass(frozen=True)
class ExternalHttpResponse:
    status_code: int
    content_type: str
    headers: dict[str, str]
    body: bytes
    elapsed_ms: int

    def json(self) -> Any:
        try:
            return json.loads(self.body)
        except (ValueError, RecursionError) as exc:
            raise ExternalHttpError("INVALID_JSON", "Response body is not valid JSON") from exc


@dataclass(frozen=True)
class PinnedTarget:
    dial_url: str
    host_header: str
    sni_hostname: str | None
    scheme: str


def _is_public_unicast(ip_str: str) -> bool:
    ip = ipaddress.ip_address(ip_str)
    if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped is not None:
        ip = ip.ipv4_mapped
    return (
        ip.is_global
        and not ip.is_private
        and not ip.is_loopback
        and not ip.is_link_local
        and not ip.is_multicast
        and not ip.is_reserved
        and not ip.is_unspecified
    )


def _is_loopback(ip_str: str) -> bool:
    ip = ipaddress.ip_address(ip_str)
    if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped is not None:
        ip = ip.ipv4_mapped
    return ip.is_loopback


def _resolve_host_ips(hostname: str, port: int) -> list[str]:
    try:
        ip = ipaddress.ip_address(hostname)
        return [str(ip)]
    except ValueError:
        pass
    try:
        infos = socket.getaddrinfo(hostname, port, type=socket.SOCK_STREAM)
    except OSError as exc:
        raise ExternalHttpError("DNS_RESOLUTION_FAILED", "Could not resolve target hostname") from exc
    ips: list[str] = []
    for info in infos:
        addr = info[4][0]
        if addr not in ips:
            ips.append(addr)
    if not ips:
        raise ExternalHttpError("DNS_RESOLUTION_FAILED", "Hostname resolved to no addresses")
    return ips


async def resolve_and_pin_url(
    url: str,
    *,
    allow_localhost_dev: bool | None = None,
) -> PinnedTarget:
    if not isinstance(url, str) or not url.strip() or len(url) > 2048:
        raise ExternalHttpError("INVALID_URL", "Target URL is empty or too long")
    parsed = urlsplit(url.strip())
    scheme = parsed.scheme.lower()
    if parsed.username or parsed.password:
        raise ExternalHttpError("INVALID_URL", "Credentials in URL are not allowed")
    hostname = (parsed.hostname or "").strip().lower()
    if not hostname:
        raise ExternalHttpError("INVALID_URL", "Target hostname is missing")
    try:
        port = parsed.port or (443 if scheme == "https" else 80)
    except ValueError as exc:
        raise ExternalHttpError("INVALID_URL", "Invalid URL port") from exc
    if port < 1 or port > 65535:
        raise ExternalHttpError("INVALID_URL", "Port out of range")

    allow_dev = (
        settings.integration_allow_localhost_dev
        if allow_localhost_dev is None
        else allow_localhost_dev
    )

    if scheme == "http":
        if not allow_dev or hostname not in _LOCALHOST_NAMES:
            raise ExternalHttpError(
                "SSRF_BLOCKED",
                "Only HTTPS public targets are allowed (localhost HTTP requires dev mode)",
            )
    elif scheme != "https":
        raise ExternalHttpError("INVALID_URL", "Only HTTPS URLs are supported")

    ips = await asyncio.to_thread(_resolve_host_ips, hostname, port)
    chosen_ip: str | None = None
    for ip_str in ips:
        if allow_dev and hostname in _LOCALHOST_NAMES and (
            _is_loopback(ip_str) or hostname == "host.docker.internal"
        ):
            chosen_ip = chosen_ip or ip_str
            continue
        if not _is_public_unicast(ip_str):
            raise ExternalHttpError(
                "SSRF_BLOCKED",
                "Target resolves to a private, loopback, or restricted IP address",
            )
        chosen_ip = chosen_ip or ip_str

    if chosen_ip is None:
        raise ExternalHttpError("SSRF_BLOCKED", "No permitted IP address resolved")

    default_port = 443 if scheme == "https" else 80
    host_header = hostname if port == default_port else f"{hostname}:{port}"
    dial_host = f"[{chosen_ip}]" if ":" in chosen_ip else chosen_ip
    path = parsed.path or "/"
    query = f"?{parsed.query}" if parsed.query else ""
    dial_url = f"{scheme}://{dial_host}:{port}{path}{query}"
    sni_hostname = hostname if scheme == "https" else None
    return PinnedTarget(
        dial_url=dial_url,
        host_header=host_header,
        sni_hostname=sni_hostname,
        scheme=scheme,
    )


async def execute_http(
    method: str,
    url: str,
    *,
    params: dict[str, Any] | None = None,
    headers: dict[str, str] | None = None,
    json_body: dict[str, Any] | None = None,
    timeout_seconds: float = DEFAULT_TIMEOUT_SECONDS,
    max_bytes: int = DEFAULT_MAX_BYTES,
    allow_localhost_dev: bool | None = None,
) -> ExternalHttpResponse:
    method_upper = method.upper()
    if method_upper not in {"GET", "POST"}:
        raise ExternalHttpError("METHOD_NOT_ALLOWED", f"Unsupported method {method_upper}")

    bounded_timeout = min(max(float(timeout_seconds), 0.5), MAX_TIMEOUT_SECONDS)
    started = time.perf_counter()

    try:
        async with asyncio.timeout(bounded_timeout):
            pinned = await resolve_and_pin_url(url, allow_localhost_dev=allow_localhost_dev)
            req_headers = {
                "Host": pinned.host_header,
                "Accept": "application/json, text/yaml, application/yaml, text/plain",
                "Accept-Encoding": "identity",
                "User-Agent": "NexusHub-Fin-AI/1.0",
            }
            if headers:
                for k, v in headers.items():
                    if k.lower() in {"host", "accept-encoding", "content-length"}:
                        continue
                    req_headers[k] = v

            extensions = (
                {"sni_hostname": pinned.sni_hostname}
                if pinned.sni_hostname
                else None
            )

            async with httpx.AsyncClient(
                trust_env=False,
                follow_redirects=False,
            ) as client:
                async with client.stream(
                    method_upper,
                    pinned.dial_url,
                    params=params,
                    headers=req_headers,
                    json=json_body,
                    extensions=extensions,
                ) as response:
                    if 300 <= response.status_code < 400:
                        raise ExternalHttpError("REDIRECT_BLOCKED", "HTTP redirects are blocked")
                    encoding = response.headers.get("content-encoding", "identity").lower().strip()
                    if encoding and encoding != "identity":
                        raise ExternalHttpError(
                            "UNSUPPORTED_ENCODING",
                            "Compressed responses are not accepted",
                        )
                    body = bytearray()
                    async for chunk in response.aiter_raw():
                        if len(body) + len(chunk) > max_bytes:
                            raise ExternalHttpError(
                                "RESPONSE_TOO_LARGE",
                                f"Response exceeded {max_bytes} bytes limit",
                            )
                        body.extend(chunk)
                    elapsed_ms = int((time.perf_counter() - started) * 1000)
                    resp_headers = {k.lower(): v for k, v in response.headers.items()}
                    content_type = resp_headers.get("content-type", "").split(";")[0].strip().lower()
                    return ExternalHttpResponse(
                        status_code=response.status_code,
                        content_type=content_type,
                        headers=resp_headers,
                        body=bytes(body),
                        elapsed_ms=elapsed_ms,
                    )
    except ExternalHttpError:
        raise
    except (TimeoutError, httpx.TimeoutException) as exc:
        raise ExternalHttpError("TIMEOUT", "External request timed out") from exc
    except httpx.HTTPError as exc:
        raise ExternalHttpError("NETWORK_ERROR", "External HTTP request failed") from exc
    except OSError as exc:
        raise ExternalHttpError("NETWORK_ERROR", "External network error") from exc
