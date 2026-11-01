package iuh.fit.storageservice.service;

import java.util.UUID;
import java.util.regex.Pattern;

public final class ClientUploadKey {

    private static final Pattern FOLDER_PATTERN = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*");
    private static final int MAX_FOLDER_LENGTH = 200;
    private static final int MAX_FILE_NAME_LENGTH = 100;

    private ClientUploadKey() {
    }

    public static String build(String folder, String fileName) {
        if (folder == null || folder.length() > MAX_FOLDER_LENGTH || !FOLDER_PATTERN.matcher(folder).matches()) {
            throw new IllegalArgumentException("Invalid upload folder");
        }
        return folder + "/" + UUID.randomUUID() + "_" + cleanFileName(fileName);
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
