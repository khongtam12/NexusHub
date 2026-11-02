from dataclasses import dataclass, field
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
    JUDGE = "judge"
    EMBEDDING = "embedding"
    RERANKER = "reranker"


@dataclass(frozen=True)
class ModelRoute:
    provider: Provider
    model: str
    base_url: str = ""
    api_key: str = field(default="", repr=False, compare=False)
    api_key_env: str = field(default="", compare=False)


@dataclass(frozen=True)
class StructuredCallResult:
    text: str
    input_tokens: int | None = None
    output_tokens: int | None = None


class EmbeddingTaskType(str, Enum):
    QUERY = "RETRIEVAL_QUERY"
    DOCUMENT = "RETRIEVAL_DOCUMENT"
