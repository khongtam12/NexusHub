package iuh.fit.knowledgeservice.service.media;

public record OcrResult(String text, Double confidence, String language) {
}
