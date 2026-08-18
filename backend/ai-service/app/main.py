from fastapi import FastAPI

app = FastAPI(title="ai-service", version="0.1.0")


@app.get("/health")
async def health() -> dict:
    return {"status": "ok"}
