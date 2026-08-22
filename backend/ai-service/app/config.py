from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    port: int = 8090

    redis_addr: str = "redis:6379"

    contact_service_base_url: str = "http://contact-service:8089"
    conversation_service_base_url: str = "http://conversation-service:8086"
    message_service_base_url: str = "http://message-service:8087"
    channel_service_base_url: str = "http://channel-service:8084"
    # Epic 2 (knowledge-epic2-ai-sync-plan-v0.1.md §3.2).
    knowledge_service_base_url: str = "http://knowledge-service:8092"

    qdrant_url: str = "http://qdrant:6333"
    opensearch_url: str = "http://opensearch:9200"

    # Epic 2 (knowledge-epic2-ai-sync-plan-v0.1.md §3.1/§3.6) -- cùng biến
    # RABBITMQ_HOST/PORT/USERNAME/PASSWORD đã dùng chung toàn hệ thống
    # (docker-compose.yml), trước đó ai-service chưa cần tới RabbitMQ.
    rabbitmq_host: str = "rabbitmq"
    rabbitmq_port: int = 5672
    rabbitmq_username: str = "guest"
    rabbitmq_password: str = "guest"

    # Repo convention is MONGO_URI_<SERVICE_NAME> (MONGO_URI_MESSAGE,
    # MONGO_URI_NOTIFICATION); field stays mongo_uri_trace internally
    # since that's what it actually holds (Trace collection, not the
    # service's whole DB).
    mongo_uri_trace: str = Field(default="", validation_alias="MONGO_URI_AI_SERVICE")

    gemini_api_key: str = ""
    openai_api_key: str = ""
    anthropic_api_key: str = ""
    cohere_api_key: str = ""


settings = Settings()
