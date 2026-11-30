package iuh.fit.knowledgeservice.dto.response;

import java.time.Instant;

public record KnowledgePdfReadResponse(String url, Instant expiresAt) {
}
