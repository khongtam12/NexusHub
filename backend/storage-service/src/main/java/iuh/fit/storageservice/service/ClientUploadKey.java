package iuh.fit.storageservice.service;

import java.util.UUID;
import java.util.regex.Pattern;

public final class ClientUploadKey {

    private static final Pattern FOLDER_PATTERN = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");
    private static final int MAX_FOLDER_LENGTH = 200;
    private static final int MAX_FILE_NAME_LENGTH = 100;
    private static final String CHAT_PREFIX = "chat/attachments/v2";
    public static final String KNOWLEDGE_ATTACHMENT_PREFIX = "knowledge-attachments/v2";
    private static final String TENANT_PATTERN = "[A-Za-z0-9_-]{1,64}";
    private static final Pattern PRIVATE_CHAT_KEY = Pattern.compile(
            CHAT_PREFIX + "/" + TENANT_PATTERN + "/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}");

    /**
     * Private email files, each area with its own writer:
     * <ul>
     *   <li>{@code attachments}: inbound email attachments, written by notification-service</li>
     *   <li>{@code outbound}: files an agent attaches to an email reply, uploaded by the browser</li>
     *   <li>{@code templates}: files and inline images of email templates, uploaded by the browser</li>
     *   <li>{@code raw}: raw {@code .eml} copies of emails that failed to process; never signed for reading</li>
     * </ul>
     */
    public enum EmailArea {
        ATTACHMENTS("attachments"), OUTBOUND("outbound"), TEMPLATES("templates"), RAW("raw");

        private final String segment;

        EmailArea(String segment) {
            this.segment = segment;
        }

        public String prefix(String tenantId) {
            return "email/" + segment + "/v2/" + tenantId + "/";
        }
    }

    private static final Pattern PRIVATE_EMAIL_NAMESPACE =
            Pattern.compile("email/(attachments|outbound|templates|raw)/v2(/.*)?");
    private static final Pattern PRIVATE_EMAIL_NAME = Pattern.compile("[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}");

    /** Images that must load without a session: avatars (per user), brand and widget logos (per workspace). */
    public enum PublicAssetKind {
        AVATAR("avatars"), BRAND("brand"), WIDGET("widget");

        private final String segment;

        PublicAssetKind(String segment) {
            this.segment = segment;
        }
    }

    private static final Pattern PUBLIC_ASSET_KEY = Pattern.compile(
            "public/(avatars|brand|widget)/" + TENANT_PATTERN + "/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}");

    private ClientUploadKey() {
    }

    /** {@code owner} is the user for avatars and the workspace for brand and widget logos. */
    public static String publicAsset(PublicAssetKind kind, String owner, String fileName) {
        if (kind == null || owner == null || !owner.matches(TENANT_PATTERN)) {
            throw new IllegalArgumentException("Invalid public asset owner");
        }
        return "public/" + kind.segment + "/" + owner + "/" + UUID.randomUUID() + "_" + cleanFileName(fileName);
    }

    public static boolean isPublicAssetKey(String key) {
        return key != null && PUBLIC_ASSET_KEY.matcher(key).matches();
    }

    public static String build(String folder, String fileName) {
        if (folder == null || folder.length() > MAX_FOLDER_LENGTH || !FOLDER_PATTERN.matcher(folder).matches()) {
            throw new IllegalArgumentException("Invalid upload folder");
        }
        return folder + "/" + UUID.randomUUID() + "_" + cleanFileName(fileName);
    }

    public static String forClient(String folder, String fileName, String tenantId) {
        if ("knowledges".equals(folder)) {
            if (tenantId == null || !tenantId.matches("[A-Za-z0-9_-]{1,64}")) {
                throw new IllegalArgumentException("Tenant is required for PDF uploads");
            }
            return build("knowledges/pdf/" + tenantId, fileName);
        }
        if (folder != null && (folder.equals("knowledges/pdf") || folder.startsWith("knowledges/pdf/")
                || isPrivateChatNamespace(folder) || isPrivateEmailNamespace(folder) || isKnowledgeAttachmentNamespace(folder)
                || folder.equals("public") || folder.startsWith("public/"))) {
            throw new IllegalArgumentException("Reserved upload folder");
        }
        return build(folder, fileName);
    }

    public static String privateChat(String tenantId, String fileName) {
        if (tenantId == null || !tenantId.matches(TENANT_PATTERN)) {
            throw new IllegalArgumentException("Invalid chat attachment workspace");
        }
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("Missing chat attachment file name");
        }
        return build(CHAT_PREFIX + "/" + tenantId, fileName);
    }

    public static String privateEmail(EmailArea area, String tenantId, String fileName) {
        if (area == null || tenantId == null || !tenantId.matches(TENANT_PATTERN)) {
            throw new IllegalArgumentException("Invalid email file workspace");
        }
        return area.prefix(tenantId) + UUID.randomUUID() + "_" + cleanFileName(fileName);
    }

    public static boolean isPrivateEmailNamespace(String key) {
        return key != null && PRIVATE_EMAIL_NAMESPACE.matcher(key).matches();
    }

    /** True when {@code key} is a file of {@code tenantId} in one of the given email areas. */
    public static boolean isPrivateEmailKey(String tenantId, String key, EmailArea... areas) {
        if (tenantId == null || !tenantId.matches(TENANT_PATTERN) || key == null) {
            return false;
        }
        for (EmailArea area : areas) {
            String name = key.startsWith(area.prefix(tenantId)) ? key.substring(area.prefix(tenantId).length()) : null;
            if (name != null && PRIVATE_EMAIL_NAME.matcher(name).matches()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isPrivateChatNamespace(String key) {
        return key != null && (key.equals(CHAT_PREFIX) || key.startsWith(CHAT_PREFIX + "/"));
    }

    public static boolean isKnowledgeAttachmentNamespace(String key) {
        return key != null && (key.equals("knowledge-attachments") || key.startsWith("knowledge-attachments/"));
    }

    public static void requireKnowledgeAttachmentKey(String tenantId, String contentId, String key) {
        if (tenantId == null || !tenantId.matches(TENANT_PATTERN)
                || contentId == null || !contentId.matches(TENANT_PATTERN)
                || key == null
                || !key.matches(KNOWLEDGE_ATTACHMENT_PREFIX + "/" + tenantId + "/" + contentId + "/[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid article attachment key");
        }
    }

    public static void requireKnowledgePdfKey(String tenantId, String key) {
        if (tenantId == null || !tenantId.matches(TENANT_PATTERN) || key == null
                || !key.matches("knowledges/pdf/" + tenantId + "/[A-Za-z0-9_-][A-Za-z0-9_.-]{0,199}")) {
            throw new IllegalArgumentException("Invalid workspace PDF key");
        }
    }

    public static void requirePrivateChatKey(String tenantId, String key) {
        if (tenantId == null || !tenantId.matches(TENANT_PATTERN) || key == null
                || !PRIVATE_CHAT_KEY.matcher(key).matches() || !key.startsWith(CHAT_PREFIX + "/" + tenantId + "/")) {
            throw new IllegalArgumentException("Invalid workspace chat attachment key");
        }
    }

    /**
     * Keys written by the pre-v2 flows. Callers only pass keys read from their own records, never from a
     * browser, and must apply the D6 rules before asking for a legacy key to be signed.
     * <ul>
     *   <li>Inbound channel media: {@code {platform}/{tenant}/{channel}/{hint}/{uuid}[.ext]}</li>
     *   <li>Widget visitor uploads: {@code widget/{tenant}/{channel}/{millis}_{8 hex}_{name}}</li>
     *   <li>Agent uploads, which never carried a tenant: {@code chat/attachments/{uuid}_{name}}</li>
     * </ul>
     */
    private static final Pattern LEGACY_TENANTLESS_CHAT_KEY = Pattern.compile(
            "chat/attachments/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}");

    static boolean isLegacyChatKey(String tenantId, String key) {
        if (tenantId == null || !tenantId.matches(TENANT_PATTERN) || key == null || key.contains("..")) {
            return false;
        }
        String tenant = Pattern.quote(tenantId);
        return key.matches("(facebook|instagram|telegram|zalo_bot)/" + tenant
                        + "/[A-Za-z0-9_-]{1,128}/[A-Za-z0-9_-]{1,128}/[0-9a-f-]{36}(\\.[A-Za-z0-9]{1,10})?")
                || key.matches("widget/" + tenant + "/[A-Za-z0-9_-]{1,128}/[0-9]{1,19}_[0-9a-f]{8}_[A-Za-z0-9_.-]{1,200}")
                || LEGACY_TENANTLESS_CHAT_KEY.matcher(key).matches();
    }

    /**
     * Conversation files: chat v2 keys and email v2 keys (except raw emails) must belong to the tenant;
     * legacy chat keys are accepted only when the caller asks for them.
     */
    public static void requireReadableChatKey(String tenantId, String key, boolean allowLegacy) {
        if (isPrivateEmailNamespace(key)) {
            if (!isPrivateEmailKey(tenantId, key, EmailArea.ATTACHMENTS, EmailArea.OUTBOUND, EmailArea.TEMPLATES)) {
                throw new IllegalArgumentException("Invalid workspace email file key");
            }
            return;
        }
        if (isPrivateChatNamespace(key)) {
            requirePrivateChatKey(tenantId, key);
            return;
        }
        if (!allowLegacy || !isLegacyChatKey(tenantId, key)) {
            throw new IllegalArgumentException("Invalid workspace chat attachment key");
        }
    }

    static String cleanFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "file";
        }
        String cleaned = fileName.trim().replaceAll("[^a-zA-Z0-9.-]", "_");
        if (cleaned.length() > MAX_FILE_NAME_LENGTH) {
            cleaned = cleaned.substring(cleaned.length() - MAX_FILE_NAME_LENGTH);
        }
        return cleaned;
    }
}
