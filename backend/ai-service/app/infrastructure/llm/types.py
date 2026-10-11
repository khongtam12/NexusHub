from enum import Enum


class Provider(str, Enum):
    GEMINI = "gemini"
    OPENAI = "openai"
    ANTHROPIC = "anthropic"
    COHERE = "cohere"


class Role(str, Enum):
    GENERATOR = "generator"
    ROUTER = "router"
    VERIFIER = "verifier"
    EMBEDDING = "embedding"
    RERANKER = "reranker"


class EmbeddingTaskType(str, Enum):
    QUERY = "RETRIEVAL_QUERY"
    DOCUMENT = "RETRIEVAL_DOCUMENT"
