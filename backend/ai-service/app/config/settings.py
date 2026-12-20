from pathlib import Path

from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


SERVICE_ROOT = Path(__file__).resolve().parents[2]


def _repository_root() -> Path:
    """Find the checkout root locally and fall back safely inside containers."""
    for candidate in (SERVICE_ROOT, *SERVICE_ROOT.parents):
        if (candidate / "docker-compose.yml").is_file():
            return candidate
    return SERVICE_ROOT


REPOSITORY_ROOT = _repository_root()


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=(REPOSITORY_ROOT / ".env", SERVICE_ROOT / ".env"),
        env_file_encoding="utf-8",
        extra="ignore",
    )

    port: int = 8090
    fin_ticket_read_enabled: bool = False
    fin_ticket_write_enabled: bool = False
    fin_ticket_write_secret: SecretStr = SecretStr("")
    fin_ticket_read_secret: SecretStr = SecretStr("")
    fin_ticket_ingress_secret: SecretStr = SecretStr("")

    policy_semantic_shadow_enabled: bool = Field(
        default=False, validation_alias="POLICY_SEMANTIC_SHADOW_ENABLED"
    )

    redis_addr: str = "redis:6379"
    verified_answer_cache_enabled: bool = Field(
        default=False, validation_alias="VERIFIED_ANSWER_CACHE_ENABLED"
    )
    verified_answer_cache_ttl_seconds: int = Field(
        default=86400, validation_alias="VERIFIED_ANSWER_CACHE_TTL_SECONDS"
    )
    fin_ai_global_enabled: bool = Field(
        default=True, validation_alias="FIN_AI_GLOBAL_ENABLED"
    )
    generator_context_max_tokens: int = Field(
        default=6000, validation_alias="GENERATOR_CONTEXT_MAX_TOKENS"
    )
    generator_business_prompt_max_tokens: int = Field(
        default=500, validation_alias="GENERATOR_BUSINESS_PROMPT_MAX_TOKENS"
    )
    generator_history_max_tokens: int = Field(
        default=1000, validation_alias="GENERATOR_HISTORY_MAX_TOKENS"
    )
    generator_knowledge_max_tokens: int = Field(
        default=3500, validation_alias="GENERATOR_KNOWLEDGE_MAX_TOKENS"
    )
    generator_recent_message_limit: int = Field(
        default=8, gt=0, validation_alias="GENERATOR_RECENT_MESSAGE_LIMIT"
    )
    token_count_safety_margin_percent: float = Field(
        default=15.0, ge=0.0, validation_alias="TOKEN_COUNT_SAFETY_MARGIN_PERCENT"
    )

    contact_service_base_url: str = "http://contact-service:8089"
    conversation_service_base_url: str = "http://conversation-service:8086"
    message_service_base_url: str = "http://message-service:8087"
    channel_service_base_url: str = "http://channel-service:8084"
    knowledge_service_base_url: str = "http://knowledge-service:8092"
    workspace_service_base_url: str = "http://workspace-service:8082"
    ai_usage_gateway_token: SecretStr = Field(default=SecretStr(""), validation_alias="AI_USAGE_GATEWAY_TOKEN")
    plan_entitlement_cache_ttl_seconds: int = Field(
        default=300, gt=0, validation_alias="PLAN_ENTITLEMENT_CACHE_TTL_SECONDS"
    )

    qdrant_url: str = "http://qdrant:6333"
    opensearch_url: str = "http://opensearch:9200"
    retrieval_mode: str = Field(
        default="hybrid_rerank", validation_alias="RETRIEVAL_MODE"
    )

    rabbitmq_host: str = "rabbitmq"
    rabbitmq_port: int = 5672
    rabbitmq_username: str = "guest"
    rabbitmq_password: str = "guest"
    knowledge_sync_max_attempts: int = Field(
        default=6, validation_alias="KNOWLEDGE_SYNC_MAX_ATTEMPTS"
    )
    knowledge_sync_retry_base_seconds: float = Field(
        default=1.0, validation_alias="KNOWLEDGE_SYNC_RETRY_BASE_SECONDS"
    )
    knowledge_sync_retry_max_seconds: float = Field(
        default=16.0, validation_alias="KNOWLEDGE_SYNC_RETRY_MAX_SECONDS"
    )
    golden_suite_queue_name: str = Field(
        default="fin-ai.golden-suite.run", validation_alias="GOLDEN_SUITE_QUEUE_NAME"
    )
    golden_suite_lease_seconds: int = Field(
        default=300, gt=0, validation_alias="GOLDEN_SUITE_LEASE_SECONDS"
    )
    golden_suite_worker_max_attempts: int = Field(
        default=3, gt=0, validation_alias="GOLDEN_SUITE_WORKER_MAX_ATTEMPTS"
    )
    golden_suite_concurrency: int = Field(
        default=1, gt=0, le=10, validation_alias="GOLDEN_SUITE_CONCURRENCY"
    )
    gap_detection_enabled: bool = Field(default=True, validation_alias="GAP_DETECTION_ENABLED")
    gap_detection_interval_seconds: int = Field(
        default=3600, gt=0, validation_alias="GAP_DETECTION_INTERVAL_SECONDS"
    )
    gap_cluster_similarity_threshold: float = Field(
        default=0.85, gt=0.0, le=1.0, validation_alias="GAP_CLUSTER_SIMILARITY_THRESHOLD"
    )
    gap_reply_window_hours: int = Field(default=24, gt=0, le=168, validation_alias="GAP_REPLY_WINDOW_HOURS")
    gap_min_reply_chars: int = Field(default=40, ge=0, validation_alias="GAP_MIN_REPLY_CHARS")
    gap_max_replies_checked: int = Field(default=5, gt=0, le=20, validation_alias="GAP_MAX_REPLIES_CHECKED")
    gap_max_message_pages: int = Field(default=5, gt=0, le=20, validation_alias="GAP_MAX_MESSAGE_PAGES")
    gap_max_handoff_attempts: int = Field(default=3, gt=0, le=10, validation_alias="GAP_MAX_HANDOFF_ATTEMPTS")
    golden_suite_recovery_scan_seconds: int = Field(
        default=15, gt=0, validation_alias="GOLDEN_SUITE_RECOVERY_SCAN_SECONDS"
    )
    golden_suite_pending_stale_seconds: int = Field(
        default=30, gt=0, validation_alias="GOLDEN_SUITE_PENDING_STALE_SECONDS"
    )
    golden_suite_recovery_retry_seconds: int = Field(
        default=60, gt=0, validation_alias="GOLDEN_SUITE_RECOVERY_RETRY_SECONDS"
    )
    golden_suite_recovery_batch_size: int = Field(
        default=100, gt=0, le=1000, validation_alias="GOLDEN_SUITE_RECOVERY_BATCH_SIZE"
    )


    mongo_uri_trace: str = Field(default="", validation_alias="MONGO_URI_AI_SERVICE")


    gemini_api_key: str = Field(default="", validation_alias="GEMINI_API_KEY")
    openai_api_key: str = Field(default="", validation_alias="OPENAI_API_KEY")
    anthropic_api_key: str = Field(default="", validation_alias="ANTHROPIC_API_KEY")
    cohere_api_key: str = Field(default="", validation_alias="COHERE_API_KEY")
    gemini_base_url: str = Field(
        default="https://generativelanguage.googleapis.com/v1beta",
        validation_alias="GEMINI_BASE_URL",
    )
    openai_base_url: str = Field(
        default="https://api.openai.com/v1", validation_alias="OPENAI_BASE_URL"
    )
    anthropic_base_url: str = Field(
        default="https://api.anthropic.com/v1", validation_alias="ANTHROPIC_BASE_URL"
    )
    cohere_base_url: str = Field(
        default="https://api.cohere.com/v2", validation_alias="COHERE_BASE_URL"
    )

    generator_provider: str = Field(default="openai", validation_alias="GENERATOR_PROVIDER")
    generator_model: str = Field(default="gpt-5-mini", validation_alias="GENERATOR_MODEL")
    generator_fallback_provider: str = Field(
        default="gemini", validation_alias="GENERATOR_FALLBACK_PROVIDER"
    )
    generator_fallback_model: str = Field(
        default="gemini-2.5-flash", validation_alias="GENERATOR_FALLBACK_MODEL"
    )
    generator_base_url: str = Field(default="", validation_alias="GENERATOR_BASE_URL")
    generator_api_key: str = Field(default="", validation_alias="GENERATOR_API_KEY")
    generator_fallback_base_url: str = Field(
        default="", validation_alias="GENERATOR_FALLBACK_BASE_URL"
    )
    generator_fallback_api_key: str = Field(
        default="", validation_alias="GENERATOR_FALLBACK_API_KEY"
    )

    router_provider: str = Field(default="openai", validation_alias="ROUTER_PROVIDER")
    router_model: str = Field(default="gpt-5-mini", validation_alias="ROUTER_MODEL")
    router_fallback_provider: str = Field(
        default="gemini", validation_alias="ROUTER_FALLBACK_PROVIDER"
    )
    router_fallback_model: str = Field(
        default="gemini-2.5-flash", validation_alias="ROUTER_FALLBACK_MODEL"
    )
    router_base_url: str = Field(default="", validation_alias="ROUTER_BASE_URL")
    router_api_key: str = Field(default="", validation_alias="ROUTER_API_KEY")
    router_fallback_base_url: str = Field(
        default="", validation_alias="ROUTER_FALLBACK_BASE_URL"
    )
    router_fallback_api_key: str = Field(
        default="", validation_alias="ROUTER_FALLBACK_API_KEY"
    )

    verifier_provider: str = Field(default="gemini", validation_alias="VERIFIER_PROVIDER")
    verifier_model: str = Field(default="gemini-2.5-flash", validation_alias="VERIFIER_MODEL")
    verifier_fallback_provider: str = Field(
        default="openai", validation_alias="VERIFIER_FALLBACK_PROVIDER"
    )
    verifier_fallback_model: str = Field(
        default="gpt-5-mini", validation_alias="VERIFIER_FALLBACK_MODEL"
    )
    verifier_base_url: str = Field(default="", validation_alias="VERIFIER_BASE_URL")
    verifier_api_key: str = Field(default="", validation_alias="VERIFIER_API_KEY")
    verifier_fallback_base_url: str = Field(
        default="", validation_alias="VERIFIER_FALLBACK_BASE_URL"
    )
    verifier_fallback_api_key: str = Field(
        default="", validation_alias="VERIFIER_FALLBACK_API_KEY"
    )
    verify_b_gemini_decisions_enabled: bool = Field(
        default=False, validation_alias="VERIFY_B_GEMINI_DECISIONS_ENABLED"
    )
    verify_b_gemini_decisions_min_confidence: float = Field(
        default=0.9, ge=0.5, le=1.0,
        validation_alias="VERIFY_B_GEMINI_DECISIONS_MIN_CONFIDENCE",
    )

    judge_enabled: bool = Field(default=False, validation_alias="JUDGE_ENABLED")
    judge_gate_mode: str = Field(default="ADVISORY", validation_alias="JUDGE_GATE_MODE")
    judge_provider: str = Field(default="gemini", validation_alias="JUDGE_PROVIDER")
    judge_model: str = Field(default="gemini-2.5-flash", validation_alias="JUDGE_MODEL")
    judge_fallback_provider: str = Field(default="", validation_alias="JUDGE_FALLBACK_PROVIDER")
    judge_fallback_model: str = Field(default="", validation_alias="JUDGE_FALLBACK_MODEL")
    judge_base_url: str = Field(default="", validation_alias="JUDGE_BASE_URL")
    judge_api_key: str = Field(default="", validation_alias="JUDGE_API_KEY")
    judge_fallback_base_url: str = Field(
        default="", validation_alias="JUDGE_FALLBACK_BASE_URL"
    )
    judge_fallback_api_key: str = Field(
        default="", validation_alias="JUDGE_FALLBACK_API_KEY"
    )
    judge_pass_threshold: float = Field(
        default=0.8, ge=0.0, le=1.0, validation_alias="JUDGE_PASS_THRESHOLD"
    )
    judge_calibration_min_reviews: int = Field(
        default=50, ge=1, validation_alias="JUDGE_CALIBRATION_MIN_REVIEWS"
    )
    judge_calibration_min_critical_reviews: int = Field(
        default=10, ge=0, validation_alias="JUDGE_CALIBRATION_MIN_CRITICAL_REVIEWS"
    )
    judge_calibration_min_agreement: float = Field(
        default=0.85, ge=0.0, le=1.0,
        validation_alias="JUDGE_CALIBRATION_MIN_AGREEMENT",
    )
    judge_calibration_required_categories: str = Field(
        default="FAQ,POLICY,SAFETY,HANDOFF,IMAGE",
        validation_alias="JUDGE_CALIBRATION_REQUIRED_CATEGORIES",
    )
    judge_shadow_min_runs: int = Field(
        default=3, ge=1, validation_alias="JUDGE_SHADOW_MIN_RUNS"
    )
    judge_shadow_max_provider_error_rate: float = Field(
        default=0.05, ge=0.0, le=1.0,
        validation_alias="JUDGE_SHADOW_MAX_PROVIDER_ERROR_RATE",
    )

    embedding_provider: str = Field(default="gemini", validation_alias="EMBEDDING_PROVIDER")
    embedding_model: str = Field(default="gemini-embedding-001", validation_alias="EMBEDDING_MODEL")
    embedding_base_url: str = Field(default="", validation_alias="EMBEDDING_BASE_URL")
    embedding_api_key: str = Field(default="", validation_alias="EMBEDDING_API_KEY")
    embedding_dimension: int = Field(default=768, validation_alias="EMBEDDING_DIMENSION")
    embedding_profile_id: str = Field(
        default="gemini-embedding-001-768-v1", validation_alias="EMBEDDING_PROFILE_ID"
    )

    reranker_provider: str = Field(default="cohere", validation_alias="RERANKER_PROVIDER")
    reranker_model: str = Field(default="rerank-v4.0-pro", validation_alias="RERANKER_MODEL")
    reranker_base_url: str = Field(default="", validation_alias="RERANKER_BASE_URL")
    reranker_api_key: str = Field(default="", validation_alias="RERANKER_API_KEY")

    knowledge_vector_collection: str = Field(
        default="kb_chunks_gemini_v1", validation_alias="KNOWLEDGE_VECTOR_COLLECTION"
    )
    knowledge_search_index: str = Field(
        default="kb_chunks", validation_alias="KNOWLEDGE_SEARCH_INDEX"
    )

    bypass_verification: bool = Field(default=False, validation_alias="BYPASS_VERIFICATION")

    integration_master_key: SecretStr = Field(
        default=SecretStr(""), validation_alias="INTEGRATION_MASTER_KEY"
    )
    integration_allow_localhost_dev: bool = Field(
        default=False, validation_alias="INTEGRATION_ALLOW_LOCALHOST_DEV"
    )
    integration_max_active_tools_per_tenant: int = Field(
        default=10, ge=1, le=50, validation_alias="INTEGRATION_MAX_ACTIVE_TOOLS_PER_TENANT"
    )


settings = Settings()
