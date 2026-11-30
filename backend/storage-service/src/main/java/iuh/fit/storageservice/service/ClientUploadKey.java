package iuh.fit.storageservice.service;

import java.util.UUID;
import java.util.regex.Pattern;

public final class ClientUploadKey {

    private static final Pattern FOLDER_PATTERN = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");
    private static final int MAX_FOLDER_LENGTH = 200;
    private static final int MAX_FILE_NAME_LENGTH = 100;
    private static final String CHAT_PREFIX = "chat/attachments/v2";
    private static final String TENANT_PATTERN = "[A-Za-z0-9_-]{1,64}";
    private static final Pattern PRIVATE_CHAT_KEY = Pattern.compile(
            CHAT_PREFIX + "/" + TENANT_PATTERN + "/[0-9a-f-]{36}_[A-Za-z0-9_.-]{1,100}");

    private ClientUploadKey() {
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
                || isPrivateChatNamespace(folder))) {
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

    public static boolean isPrivateChatNamespace(String key) {
        return key != null && (key.equals(CHAT_PREFIX) || key.startsWith(CHAT_PREFIX + "/"));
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
