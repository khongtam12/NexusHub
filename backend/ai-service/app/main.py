"""AI service composition root.

Only process-level wiring belongs here. HTTP contracts are owned by routers
and background-worker lifecycle is owned by ``bootstrap.lifespan``.
"""

import logging
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))




logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
logging.getLogger("httpx").setLevel(logging.WARNING)

from fastapi import FastAPI

from app.api.routers import context_reconstruction, deployment, health, internal_jobs, knowledge_ai, knowledge_generations, policy_versions, prompt_versions, test_lab
from app.bootstrap.lifespan import lifespan

app = FastAPI(title="ai-service", version="0.1.0", lifespan=lifespan)
app.include_router(health.router)
app.include_router(internal_jobs.router)
app.include_router(knowledge_ai.router)
app.include_router(knowledge_generations.router)
app.include_router(context_reconstruction.router)
app.include_router(policy_versions.router)
app.include_router(prompt_versions.router)
app.include_router(test_lab.router)
app.include_router(deployment.router)


if __name__ == "__main__":
    import uvicorn

    from app.config.settings import settings

    uvicorn.run("app.main:app", host="0.0.0.0", port=settings.port, reload=True)
