from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=(r"D:\DoAn\DATN\.env", ".env"),
        extra="ignore",
    )
    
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

    # API keys are always loaded from environment variables. Keeping the
    # aliases explicit avoids relying on implicit name mapping and makes it
    # clear which env var each provider expects.
    gemini_api_key: str = Field(default="", validation_alias="GEMINI_API_KEY")
    openai_api_key: str = Field(default="", validation_alias="OPENAI_API_KEY")
    anthropic_api_key: str = Field(default="", validation_alias="ANTHROPIC_API_KEY")
    cohere_api_key: str = Field(default="", validation_alias="COHERE_API_KEY")

    # Role -> model mapping. Providers stay code-defined, models are env-driven
    # so experiments and provider-side upgrades do not require code changes.
    generator_model: str = Field(default="gpt-5-mini", validation_alias="GENERATOR_MODEL")
    router_model: str = Field(default="gpt-5-mini", validation_alias="ROUTER_MODEL")
    verifier_model: str = Field(default="gemini-2.5-flash", validation_alias="VERIFIER_MODEL")
    embedding_model: str = Field(default="gemini-embedding-001", validation_alias="EMBEDDING_MODEL")
    reranker_model: str = Field(default="rerank-v4.0-pro", validation_alias="RERANKER_MODEL")
    
    # Bypass kiểm chứng phục vụ việc debug lỗi RAG
    bypass_verification: bool = Field(default=False, validation_alias="BYPASS_VERIFICATION")


settings = Settings()

