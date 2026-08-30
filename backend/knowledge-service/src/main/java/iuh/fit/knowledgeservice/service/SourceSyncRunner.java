package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.config.AsyncConfig;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.crawl.CrawlConfig;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.crawl.UrlNormalizer;
import iuh.fit.knowledgeservice.service.crawl.WebCrawler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Giai đoạn D6 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
 * thân của một lần sync, chạy NỀN.
 *
 * <p>Ràng buộc kiến trúc quan trọng: method {@code @Async} KHÔNG được
 * {@code @Transactional}. Mọi thao tác DB đi qua bean khác
 * ({@link SourceSyncRunService}, {@link SourceContentUpserter}) để proxy
 * transaction của Spring thực sự áp dụng -- đúng bẫy self-invocation đã gặp
 * ở Epic 1.7 và giải bằng cách tách {@code KnowledgeContentBulkService}.
 *
 * <p>Bean này cố ý KHÔNG phụ thuộc {@code KnowledgeSourceService} (chiều
 * ngược lại mới đúng: service kích hoạt runner) -- tránh phụ thuộc vòng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SourceSyncRunner {

    private final SourceSyncRunService runService;
    private final SourceContentUpserter upserter;
    private final KnowledgeSourceRepository sourceRepository;
    private final WebCrawler webCrawler;
    private final SafeHttpFetcher fetcher;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Ghi tiến độ xuống DB sau mỗi N trang -- UI poll 2s cần thấy số nhích. */
    private static final int PROGRESS_FLUSH_EVERY = 5;

    /** Giai đoạn H3 -- số lần FAILED liên tiếp trước khi tự tắt auto-sync. */
    static final int CONSECUTIVE_FAILURES_TO_BREAK = 3;

    @Async(AsyncConfig.SOURCE_SYNC_EXECUTOR)
    public void run(String runId, String tenantId, String sourceId, String userId) {
        // Claim ở tầng DB: 0 dòng = instance khác đã giành được -> bỏ qua im
        // lặng, KHÔNG log lỗi (đó là hành vi đúng, không phải sự cố).
        if (!runService.claim(runId)) {
            log.debug("Run {} đã được instance khác giành, bỏ qua", runId);
            return;
        }

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        KnowledgeSource source = sourceRepository.findByIdAndTenantId(sourceId, tenantId).orElse(null);
        if (source == null) {
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED, "Source không còn tồn tại");
            return;
        }

        try {
            if (source.getConnectorKind() == ConnectorKind.PDF_UPLOAD) {
                syncPdf(runId, tenantId, userId, source, counters);
            } else if (source.getConnectorKind() == ConnectorKind.WEBSITE_CRAWL) {
                syncWebsite(runId, tenantId, userId, source, counters);
            } else {
                runService.finish(runId, counters, SourceSyncRunStatus.FAILED,
                        "Connector chưa hỗ trợ: " + source.getConnectorKind()
                                + " (chỉ PDF_UPLOAD/WEBSITE_CRAWL, OAuth connector hoãn)");
                markSource(source, SourceSyncStatus.BROKEN, "Connector chưa hỗ trợ: " + source.getConnectorKind());
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED, "Bị ngắt giữa chừng");
        } catch (Exception e) {
            log.warn("Sync run {} thất bại: {}", runId, e.getMessage());
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED, e.getMessage());
            markSource(source, SourceSyncStatus.BROKEN, e.getMessage());
        }
    }

    private void syncPdf(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception {
        String fileUrl = objectMapper.readTree(source.getConfig()).path("fileUrl").asText(null);
        if (fileUrl == null || fileUrl.isBlank()) {
            throw new IllegalArgumentException("config thiếu field \"fileUrl\"");
        }
        counters.found = 1;
        String body = extractPdfText(fetcher.fetchBytes(fileUrl));
        // PDF: external_ref = fileUrl (§4.1 v0.1) -- 1 source = 1 file = 1 content.
        applyOutcome(counters, upserter.upsertPage(tenantId, userId, source, fileUrl, source.getName(), body, true));
        finishOk(runId, counters, source, null);
    }

    private void syncWebsite(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception {
        CrawlConfig config = CrawlConfig.parse(objectMapper, source.getConfig());
        WebCrawler.DiscoveryResult discovery = webCrawler.discover(config);

        counters.found = discovery.pages().size();
        counters.skipped += discovery.skippedByRobots() + discovery.skippedByFilter();
        runService.saveProgress(runId, counters);

        // Bug tìm thấy khi bàn về việc lọc seed theo includePatterns (xem
        // SourceContentUpserter.upsertPage() javadoc) -- backfill PHẢI khớp
        // đúng URL đã cấu hình cho source, không phải "trang xếp đầu danh
        // sách". Dựa vào vị trí chỉ tình cờ đúng ở SINGLE_PAGE (nơi seed luôn
        // là trang duy nhất); SITEMAP không hề đưa seed vào discovery.pages()
        // nên "trang đầu" của nó có thể là bất kỳ URL nào trong sitemap --
        // sai ngay cả khi KHÔNG đụng gì tới includePatterns.
        String seedUrl = UrlNormalizer.normalize(config.getUrl()).orElse(config.getUrl());
        Set<String> seenRefs = new LinkedHashSet<>();
        String firstPageError = null;

        for (WebCrawler.DiscoveredPage page : discovery.pages()) {
            try {
                byte[] html = page.html();
                if (html == null) {
                    SafeHttpFetcher.FetchResult result = fetcher.fetch(page.url());
                    if (!result.isHtml()) {
                        counters.skipped++;
                        continue;
                    }
                    html = result.getBody();
                }
                Document doc = Jsoup.parse(new String(html, StandardCharsets.UTF_8), page.url());
                // Giai đoạn B -- Markdown sạch, KHÔNG doc.body().text().
                String body = HtmlContentExtractor.toMarkdown(doc);
                if (body.isBlank()) {
                    counters.skipped++;
                    continue;
                }
                String title = !doc.title().isBlank() ? doc.title() : page.url();

                seenRefs.add(page.url());
                applyOutcome(counters,
                        upserter.upsertPage(tenantId, userId, source, page.url(), title, body,
                                page.url().equals(seedUrl)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                // 1 trang lỗi không làm hỏng cả run -- đếm rồi đi tiếp.
                log.info("Trang {} lỗi: {}", page.url(), e.getMessage());
                counters.failed++;
                // Giữ lỗi ĐẦU TIÊN để hiển thị cùng trạng thái PARTIAL. Không
                // có dòng này thì UI chỉ thấy "PARTIAL" trống trơn và người
                // dùng phải mò log server mới biết vì sao (phát hiện khi test
                // SSRF ở Giai đoạn D: 3 run PARTIAL mà lastError đều null).
                if (firstPageError == null) {
                    firstPageError = page.url() + " -> " + e.getMessage();
                }
            }

            if ((counters.created + counters.updated + counters.unchanged + counters.failed) % PROGRESS_FLUSH_EVERY == 0) {
                runService.saveProgress(runId, counters);
            }
        }

        counters.missing = upserter.handleMissingPages(tenantId, source.getId(), seenRefs, config.isPruneMissing());
        finishOk(runId, counters, source, firstPageError);
    }

    private void finishOk(String runId, SourceSyncRunService.RunCounters counters, KnowledgeSource source,
            String firstPageError) {
        SourceSyncRunStatus status = classify(counters);
        // Không để FAILED mà lastError null -- UI chỉ thấy chữ "FAILED" trống
        // trơn thì người dùng phải mò log server (đúng lỗi đã vá ở Giai đoạn
        // D cho PARTIAL). Ca found=0 không đi qua vòng lặp trang nên không có
        // firstPageError nào để mượn, phải tự viết lý do.
        if (status == SourceSyncRunStatus.FAILED && firstPageError == null) {
            firstPageError = "Không lấy được trang nào từ nguồn (kiểm tra URL, robots.txt và khả năng truy cập)";
        }
        runService.finish(runId, counters, status, firstPageError);
        // Source vẫn ACTIVE khi PARTIAL: crawl được phần lớn trang không phải
        // là "nguồn hỏng". FAILED (ở đây hoặc ở nhánh catch của run()) mới
        // đặt BROKEN -- và đó cũng là thứ nuôi ngắt mạch H3.
        markSource(source, status == SourceSyncRunStatus.FAILED ? SourceSyncStatus.BROKEN : SourceSyncStatus.ACTIVE,
                firstPageError);
    }

    /**
     * Phân loại kết quả một lần crawl đã chạy tới cuối.
     *
     * <p>SỬA LỖI phát hiện khi thi công H3: bản Giai đoạn D chỉ có
     * {@code failed > 0 ? PARTIAL : SUCCEEDED}, nên một nguồn hỏng HOÀN TOÀN
     * (domain không tồn tại, site chặn sạch bot, mọi hop bị SsrfGuard chặn)
     * vẫn kết thúc PARTIAL và source vẫn ACTIVE. "PARTIAL" nghĩa là lấy được
     * phần lớn trang -- 0/1 hay 0/12 trang không phải là "phần lớn". Hệ quả
     * trước khi sửa: nguồn chết trông vẫn khoẻ, và ngắt mạch H3 (đếm FAILED
     * liên tiếp) sẽ KHÔNG BAO GIỜ nổ đúng cho ca mà §H Xác nhận #4 mô tả --
     * chính là "trỏ nguồn vào domain không tồn tại". Dấu vết của lỗi này đã
     * nằm sẵn trong nhật ký Giai đoạn D ("3 run PARTIAL mà lastError đều
     * null" lúc chạy 3 ca SSRF) nhưng lúc đó chỉ vá phần lastError.
     */
    private static SourceSyncRunStatus classify(SourceSyncRunService.RunCounters counters) {
        if (counters.found > 0 && counters.failed == counters.found) {
            return SourceSyncRunStatus.FAILED;
        }
        // Không phát hiện được trang nào VÀ cũng không bỏ qua trang nào:
        // discovery không lấy nổi sitemap/trang seed. Khác hẳn ca found=0 vì
        // include/exclude lọc hết (skipped > 0) -- đó là cấu hình chưa đúng,
        // không phải nguồn hỏng.
        if (counters.found == 0 && counters.skipped == 0) {
            return SourceSyncRunStatus.FAILED;
        }
        // Mọi trang đều SKIPPED_ALREADY_PUBLISHED (nguồn autoPublish=false đã
        // publish hết) rơi vào đây -> SUCCEEDED, đúng: đó là trạng thái ổn
        // định bình thường, không phải sự cố.
        return counters.failed > 0 ? SourceSyncRunStatus.PARTIAL : SourceSyncRunStatus.SUCCEEDED;
    }

    private void applyOutcome(SourceSyncRunService.RunCounters counters, SourceContentUpserter.PageOutcome outcome) {
        switch (outcome) {
            case CREATED -> counters.created++;
            case UPDATED -> counters.updated++;
            case SKIPPED_UNCHANGED -> counters.unchanged++;
            case SKIPPED_ALREADY_PUBLISHED -> {
                counters.skipped++;
                counters.changedButSkipped++;
            }
        }
    }

    /**
     * Đọc LẠI source từ DB trước khi ghi thay vì lưu entity đã nạp ở đầu
     * {@link #run}: giữa hai mốc đó là cả lần crawl (có thể hàng phút), thừa
     * thời gian để người dùng sửa nguồn hoặc
     * {@link SourceSyncScheduler} dời {@code nextSyncAt}. Lưu bản cũ sẽ ghi
     * đè im lặng những thay đổi đó -- riêng với {@code nextSyncAt} thì hậu
     * quả là mốc lịch bị lùi về giá trị cũ đã quá hạn và nguồn bị sync lại
     * ngay chu kỳ kế tiếp.
     */
    private void markSource(KnowledgeSource source, SourceSyncStatus status, String error) {
        try {
            KnowledgeSource fresh = sourceRepository
                    .findByIdAndTenantId(source.getId(), source.getTenantId())
                    .orElse(null);
            if (fresh == null) {
                return;
            }
            fresh.setSyncStatus(status);
            fresh.setLastError(error);
            if (status == SourceSyncStatus.ACTIVE) {
                fresh.setLastSyncedAt(java.time.LocalDateTime.now());
            }
            // Giai đoạn H3 -- ngắt mạch. Đặt ở đây (chứ không phải trong
            // scheduler) để cờ tắt NGAY khi lần hỏng thứ 3 kết thúc, không
            // phải đợi tới chu kỳ poll sau; và để chuỗi hỏng của lần bấm tay
            // cũng được tính -- nguồn hỏng thì hỏng với cả hai lối.
            if (status == SourceSyncStatus.BROKEN && fresh.isAutoSyncEnabled()
                    && runService.hasConsecutiveFailures(fresh.getId(), CONSECUTIVE_FAILURES_TO_BREAK)) {
                fresh.setAutoSyncEnabled(false);
                fresh.setNextSyncAt(null);
                log.warn("Ngắt mạch auto-sync cho nguồn {}: {} lần FAILED liên tiếp. Lỗi cuối: {}",
                        fresh.getId(), CONSECUTIVE_FAILURES_TO_BREAK, error);
            }
            sourceRepository.save(fresh);
        } catch (Exception e) {
            log.warn("Không cập nhật được trạng thái source {}: {}", source.getId(), e.getMessage());
        }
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
    // SourceSyncRunnerTest gọi thẳng, không cần dựng cả bean (webCrawler,
    // fetcher... không liên quan gì tới việc trích xuất PDF thuần tuý).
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
