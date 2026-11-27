"""Server-selected knowledge scopes; a query or audience flag cannot grant access."""
from enum import Enum

from app.domain.knowledge.models import Visibility


class KnowledgeScope(str, Enum):
    CUSTOMER_FIN = "customer-fin-public"
    STAFF_COPILOT = "staff-copilot-public-internal"

    @property
    def visibility(self) -> list[Visibility]:
        if self is KnowledgeScope.STAFF_COPILOT:
            return [Visibility.PUBLIC, Visibility.INTERNAL]
        return [Visibility.PUBLIC]
