package iuh.fit.knowledgeservice.model;

public enum Visibility {
    PUBLIC,
    INTERNAL,
    AGENT_ONLY;

    public static Visibility fromContentType(ContentType type) {
        return type == ContentType.PUBLIC_ARTICLE ? PUBLIC : INTERNAL;
    }
}
