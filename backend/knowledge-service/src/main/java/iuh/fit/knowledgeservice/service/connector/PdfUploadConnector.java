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

/**
 * Giai đoạn B3 (knowledge-b3-source-connector-interface-plan-v0.1.md, D4) --
 * tách nguyên văn từ {@code SourceSyncRunner.syncPdf()} (Giai đoạn D6) và
 * {@code extractPdfText()} + 3 helper (Giai đoạn G3). Hành vi giữ y hệt, chỉ
 * đổi chỗ ở.
 */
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
        // PDF: external_ref = fileUrl (§4.1 v0.1) -- 1 source = 1 file = 1 content.
        applyOutcome(counters, upserter.upsertPage(tenantId, userId, source, fileUrl, source.getName(), body, true));
        return null;
    }

    // G3 (knowledge-w1-master-execution-plan-v1.0.md) -- 2 vấn đề của bản cũ
    // (`new PDFTextStripper().getText(document)` thẳng, không xử lý gì
    // thêm): (1) không setSortByPosition -- PDF nhiều cột/box lệch thứ tự
    // đọc theo toạ độ nội bộ thay vì trái-phải-trên-xuống; (2) mỗi dòng PDF
    // là 1 lần ngắt theo BỀ RỘNG TRANG, không phải ngắt câu -- ghép thẳng
    // vào chunk mà không nối dòng thì Fin trích dẫn ra những đoạn rời rạc
    // 1 dòng cụt. Xử lý theo TỪNG TRANG (không phải getText() 1 lần cho cả
    // tài liệu) để làm được việc thứ 3: phát hiện header/footer lặp lại
    // trên ≥60% số trang (tên công ty, "Trang X/Y", ghi chú bảo mật...) và
    // lọc bỏ trước khi ghép đoạn -- nếu không chúng lặp lại y hệt trong MỌI
    // chunk của tài liệu, làm loãng embedding.
    // Package-private + static (không dùng field nào của instance) -- để
    // SourceSyncRunnerTest (nay: PdfUploadConnectorTest) gọi thẳng, không
    // cần dựng cả bean (fetcher, upserter... không liên quan gì tới việc
    // trích xuất PDF thuần tuý).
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

    /** Dòng xuất hiện (ít nhất 1 lần/trang, không đếm trùng trong cùng trang) trên ≥60% số trang -- header/footer lặp. */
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

    /** Dòng không kết thúc bằng dấu câu -> nối dòng sau (cùng 1 đoạn), có kết thúc -> xuống đoạn mới. */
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
