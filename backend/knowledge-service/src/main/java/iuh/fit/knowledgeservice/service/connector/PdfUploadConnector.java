package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.config.KnowledgeApiPaths;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.KnowledgePdfStorage;
import iuh.fit.knowledgeservice.service.media.MediaLimits;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.MirroredMedia;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class PdfUploadConnector implements SourceConnector {

    private final SourceContentUpserter upserter;
    private final KnowledgeSourceRepository sourceRepository;
    private final KnowledgePdfStorage pdfStorage;
    private final MediaMirrorService mediaMirrorService;
    private final MediaLimits mediaLimits;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public ConnectorKind kind() {
        return ConnectorKind.PDF_UPLOAD;
    }

    @Override
    public String sync(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception {
        String fileUrl = objectMapper.readTree(source.getConfig()).path("fileUrl").asText(null);
        if (fileUrl == null || fileUrl.isBlank()) {
            throw new IllegalArgumentException("config thiếu field \"fileUrl\"");
        }
        counters.found = 1;
        byte[] pdfBytes = pdfStorage.read(tenantId, source.getConfig());
        String text = extractPdfText(pdfBytes);
        ImagesSectionResult imagesResult = appendImagesSection(tenantId, source, pdfBytes, text);
        applyOutcome(counters, upserter.upsertPage(tenantId, userId, source, fileUrl, source.getName(),
                imagesResult.body(), true));
        upserter.findContentId(tenantId, source.getId(), fileUrl).ifPresent(contentId -> {
            sourceRepository.updateLastContentId(source.getId(), tenantId, contentId);
            if (!imagesResult.assetIds().isEmpty()) {
                mediaMirrorService.linkAssets(contentId, imagesResult.assetIds());
            }
        });
        return null;
    }

    private record ImagesSectionResult(String body, List<String> assetIds) {
    }

    private ImagesSectionResult appendImagesSection(String tenantId, KnowledgeSource source, byte[] pdfBytes,
            String text) throws java.io.IOException {
        List<PdfImageExtractor.ExtractedImage> images;
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            images = PdfImageExtractor.extract(document, mediaLimits.getMaxImagesPerPdf());
        }
        if (images.isEmpty()) {
            return new ImagesSectionResult(text, List.of());
        }

        Map<Integer, List<String>> mediaPathsByPage = new LinkedHashMap<>();
        List<String> assetIds = new ArrayList<>();
        for (PdfImageExtractor.ExtractedImage image : images) {
            MirroredMedia mirrored = mediaMirrorService.mirrorBytes(tenantId, source.getId(), image.pngBytes(),
                    "image/png", "pdf-page-" + image.pageNumber());
            if (mirrored == null) {
                log.info("Không mirror được ảnh trang {} (source={})", image.pageNumber(), source.getId());
                continue;
            }
            assetIds.add(mirrored.getAssetId());
            mediaPathsByPage.computeIfAbsent(image.pageNumber(), k -> new ArrayList<>())
                    .add(KnowledgeApiPaths.mediaAsset(mirrored.getAssetId()));
        }
        if (mediaPathsByPage.isEmpty()) {
            return new ImagesSectionResult(text, List.of());
        }

        StringBuilder result = new StringBuilder(text);
        for (Map.Entry<Integer, List<String>> entry : mediaPathsByPage.entrySet()) {
            result.append("\n\n(Ảnh trang ").append(entry.getKey()).append(")");
            for (String url : entry.getValue()) {
                result.append("\n![](").append(url).append(')');
            }
        }
        return new ImagesSectionResult(result.toString(), assetIds);
    }

    static String extractPdfText(byte[] pdfBytes) throws java.io.IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            int pageCount = document.getNumberOfPages();
            PdfTableText stripper = new PdfTableText();

            List<List<PdfTableText.Block>> linesByPage = new ArrayList<>();
            for (int i = 1; i <= pageCount; i++) {
                linesByPage.add(stripper.readPage(document, i));
            }

            Set<String> repeatedLines = findRepeatedLines(linesByPage, pageCount);
            return joinIntoPageSections(linesByPage, repeatedLines);
        }
    }

    private static Set<String> findRepeatedLines(List<List<PdfTableText.Block>> linesByPage, int pageCount) {
        if (pageCount <= 1) {
            return Set.of();
        }
        Map<String, Long> pagesContainingLine = linesByPage.stream()
                .flatMap(lines -> lines.stream().filter(line -> !line.table()).map(PdfTableText.Block::text).distinct())
                .collect(Collectors.groupingBy(line -> line, Collectors.counting()));
        long threshold = Math.max(2, (long) Math.ceil(pageCount * 0.6));
        return pagesContainingLine.entrySet().stream()
                .filter(e -> e.getValue() >= threshold)
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private static String joinIntoPageSections(List<List<PdfTableText.Block>> linesByPage, Set<String> repeatedLines) {
        StringBuilder result = new StringBuilder();
        for (int pageIndex = 0; pageIndex < linesByPage.size(); pageIndex++) {
            StringBuilder page = new StringBuilder();
            StringBuilder paragraph = new StringBuilder();
            for (PdfTableText.Block block : linesByPage.get(pageIndex)) {
                if (block.table()) {
                    flushParagraph(page, paragraph);
                    page.append(block.text()).append("\n\n");
                    continue;
                }
                String line = block.text();
                if (repeatedLines.contains(line)) {
                    continue;
                }
                if (!paragraph.isEmpty()) {
                    paragraph.append(' ');
                }
                paragraph.append(line);
                if (endsSentence(line)) {
                    flushParagraph(page, paragraph);
                }
            }
            flushParagraph(page, paragraph);
            if (!page.isEmpty()) {
                result.append("## PDF page ").append(pageIndex + 1).append("\n\n").append(page);
            }
        }
        return result.toString().strip();
    }

    private static void flushParagraph(StringBuilder page, StringBuilder paragraph) {
        if (!paragraph.isEmpty()) {
            page.append(paragraph).append("\n\n");
            paragraph.setLength(0);
        }
    }

    private static boolean endsSentence(String line) {
        char last = line.charAt(line.length() - 1);
        return last == '.' || last == '!' || last == '?' || last == ':' || last == ';';
    }
}
