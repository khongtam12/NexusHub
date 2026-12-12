package iuh.fit.knowledgeservice.dto.response;

public record KnowledgeQuotaStatusResponse(
        long usedBytes,
        Long limitBytes,
        boolean unlimited,
        boolean overQuota) {
}

