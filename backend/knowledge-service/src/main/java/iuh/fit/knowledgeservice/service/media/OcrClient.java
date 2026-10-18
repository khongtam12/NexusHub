package iuh.fit.knowledgeservice.service.media;

public interface OcrClient {
    boolean isConfigured();

    OcrResult extract(byte[] imageBytes, String contentType) throws Exception;
}
