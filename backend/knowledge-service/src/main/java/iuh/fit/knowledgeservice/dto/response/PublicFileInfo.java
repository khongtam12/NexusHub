package iuh.fit.knowledgeservice.dto.response;

/**
 * A file a Help Center reader can open or download: the original upload of a file-based article, or an
 * attachment of a written one. Carries no storage key or URL; links are signed on demand.
 *
 * @param kind        icon family: pdf, doc, sheet, slide, image, text, archive or other
 * @param previewable whether the browser may open it in place; everything else is download-only
 */
public record PublicFileInfo(String id, String fileName, String contentType, Long sizeBytes, String kind,
        boolean previewable) {
}
