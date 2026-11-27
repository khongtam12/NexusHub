"""AES-256-GCM encryption at rest for tenant integration credentials."""

from __future__ import annotations

import base64
import hashlib
import os

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from app.config.settings import settings

_PREFIX = "v1:"
_NONCE_BYTES = 12


class SecretBoxError(Exception):
    """Raised when integration secret encryption/decryption cannot succeed."""


def _derive_key(master_key: str | None = None) -> bytes:
    raw = (
        master_key
        if master_key is not None
        else settings.integration_master_key.get_secret_value()
    ).strip()
    if len(raw) < 16:
        raise SecretBoxError("INTEGRATION_MASTER_KEY_UNCONFIGURED")
    return hashlib.sha256(raw.encode("utf-8")).digest()


def secret_hint(plaintext: str) -> str:
    cleaned = plaintext.strip()
    if len(cleaned) <= 4:
        return "••••"
    return f"••••{cleaned[-4:]}"


def encrypt_secret(
    plaintext: str,
    *,
    aad: str = "",
    master_key: str | None = None,
) -> str:
    if not plaintext or not plaintext.strip():
        raise SecretBoxError("EMPTY_SECRET")
    key = _derive_key(master_key)
    nonce = os.urandom(_NONCE_BYTES)
    ciphertext = AESGCM(key).encrypt(
        nonce,
        plaintext.encode("utf-8"),
        aad.encode("utf-8") if aad else None,
    )
    token = base64.urlsafe_b64encode(nonce + ciphertext).decode("ascii")
    return f"{_PREFIX}{token}"


def decrypt_secret(
    token: str,
    *,
    aad: str = "",
    master_key: str | None = None,
) -> str:
    if not token or not token.startswith(_PREFIX):
        raise SecretBoxError("INVALID_CIPHERTEXT")
    key = _derive_key(master_key)
    try:
        blob = base64.urlsafe_b64decode(token[len(_PREFIX):].encode("ascii"))
    except ValueError as exc:
        raise SecretBoxError("INVALID_CIPHERTEXT") from exc
    if len(blob) <= _NONCE_BYTES + 16:
        raise SecretBoxError("INVALID_CIPHERTEXT")
    nonce, ciphertext = blob[:_NONCE_BYTES], blob[_NONCE_BYTES:]
    try:
        plaintext = AESGCM(key).decrypt(
            nonce,
            ciphertext,
            aad.encode("utf-8") if aad else None,
        )
    except InvalidTag as exc:
        raise SecretBoxError("DECRYPT_FAILED") from exc
    return plaintext.decode("utf-8")
