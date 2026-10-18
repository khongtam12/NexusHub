package iuh.fit.knowledgeservice.config;

/** Canonical HTTP paths owned by Knowledge Service. */
public final class KnowledgeApiPaths {
    public static final String ROOT = "/api/v1/knowledge";
    public static final String MEDIA = ROOT + "/media";

    private KnowledgeApiPaths() {
    }

    public static String mediaAsset(String assetId) {
        return MEDIA + "/" + assetId;
    }
}
