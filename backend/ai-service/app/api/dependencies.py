"""Dependencies shared by HTTP routers."""

from uuid import UUID

from fastapi import HTTPException


def require_tenant_id(raw_tenant_id: str | None) -> UUID:
    if not raw_tenant_id:
        raise HTTPException(status_code=400, detail="Missing X-Tenant-Id header")
    try:
        return UUID(raw_tenant_id)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid X-Tenant-Id header") from None
