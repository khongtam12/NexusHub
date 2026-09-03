package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class PdfUploadConnector implements SourceConnector {

    private final SourceContentUpserter upserter;
    private final SafeHttpFetcher fetcher;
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
        String body = extractPdfText(fetcher.fetchBytes(fileUrl));
        applyOutcome(counters, upserter.upsertPage(tenantId, userId, source, fileUrl, source.getName(), body, true));
        return null;
    }

    static String extractPdfText(byte[] pdfBytes) throws java.io.IOException {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            int pageCount = document.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);

            List<List<String>> linesByPage = new ArrayList<>();
            for (int i = 1; i <= pageCount; i++) {
                stripper.setStartPage(i);
                stripper.setEndPage(i);
                List<String> lines = stripper.getText(document).lines()
                        .map(String::strip)
                        .filter(line -> !line.isBlank())
                        .toList();
                linesByPage.add(lines);
            }

            Set<String> repeatedLines = findRepeatedLines(linesByPage, pageCount);
            return joinIntoParagraphs(linesByPage, repeatedLines);
        }
    }

    private static Set<String> findRepeatedLines(List<List<String>> linesByPage, int pageCount) {
        if (pageCount <= 1) {
            return Set.of();
        }
        Map<String, Long> pagesContainingLine = linesByPage.stream()
                .flatMap(lines -> lines.stream().distinct())
                .collect(Collectors.groupingBy(line -> line, Collectors.counting()));
        long threshold = Math.round(pageCount * 0.6);
        return pagesContainingLine.entrySet().stream()
                .filter(e -> e.getValue() >= threshold)
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private static String joinIntoParagraphs(List<List<String>> linesByPage, Set<String> repeatedLines) {
        StringBuilder result = new StringBuilder();
        StringBuilder paragraph = new StringBuilder();
        for (List<String> lines : linesByPage) {
            for (String line : lines) {
                if (repeatedLines.contains(line)) {
                    continue;
                }
                if (!paragraph.isEmpty()) {
                    paragraph.append(' ');
                }
                paragraph.append(line);
                if (endsSentence(line)) {
                    result.append(paragraph).append("\n\n");
                    paragraph.setLength(0);
                }
            }
        }
        if (!paragraph.isEmpty()) {
            result.append(paragraph);
        }
        return result.toString().strip();
    }

    private static boolean endsSentence(String line) {
        char last = line.charAt(line.length() - 1);
        return last == '.' || last == '!' || last == '?' || last == ':' || last == ';';
    }
}
