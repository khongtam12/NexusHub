from __future__ import annotations

import hashlib
from urllib.parse import urlsplit, urlunsplit

from app.infrastructure.llm.types import ModelRoute


def stable_fingerprint(*parts: object) -> str:
    """Create a stable, non-reversible identity without including provider secrets."""
    canonical = "\x1f".join(str(part).strip() for part in parts)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def base_url_fingerprint(route: ModelRoute) -> str:
    parsed = urlsplit(route.base_url.rstrip("/"))
    canonical = urlunsplit((
        parsed.scheme.lower(), parsed.netloc.lower(), parsed.path.rstrip("/"), "", "",
    ))
    return stable_fingerprint(canonical)

