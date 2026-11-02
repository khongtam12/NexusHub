def require_api_key(value: str, env_name: str, provider: str) -> str:
    key = (value or "").strip()
    if not key:
        raise RuntimeError(f"Missing {env_name}. Set it before calling {provider}.")
    return key


def endpoint(base_url: str, path: str) -> str:
    return f"{base_url.rstrip('/')}/{path.lstrip('/')}"
