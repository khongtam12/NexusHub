FROM python:3.11-slim
WORKDIR /sandbox
RUN pip install --no-cache-dir fastapi==0.141.1 uvicorn==0.52.1
COPY order_api.py .
USER 65534:65534
CMD ["uvicorn", "order_api:from_env", "--factory", "--host", "0.0.0.0", "--port", "8099", "--no-access-log"]
