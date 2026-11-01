class LLMProviderUnavailable(RuntimeError):
    """All configured routes for an LLM role failed with transient errors."""

    def __init__(self, role: str) -> None:
        self.role = role
        super().__init__(f"AI provider is temporarily unavailable for role={role}")
