package iuh.fit.knowledgeservice.service;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// Giai đoạn B (knowledge-w1-master-execution-plan-v1.0.md) -- thay
// doc.body().text() (KnowledgeSourceService.java) bằng cái này. doc.body()
// .text() trả về MỘT chuỗi không có ký tự xuống dòng nào, kèm menu/
// breadcrumb/footer/banner cookie trộn ở đầu -- đó là lý do chunker (ai-
// service) rơi hết vào nhánh dự phòng thay vì cắt theo đoạn (§4.3 v0.1,
// §3.3 v0.2). Không thêm dependency -- Jsoup đã có sẵn.
public final class HtmlContentExtractor {
    private HtmlContentExtractor() {
    }

    // Thứ tự thử, dừng ở kết quả đầu tiên tìm được.
    private static final String[] CONTENT_SELECTORS = {
            "main", "article", "[role=main]", "#content", ".content", ".markdown-body"
    };

    private static final String JUNK_SELECTOR =
            "script,style,nav,footer,header,aside,form,noscript,iframe,svg,button";

    // Widget UI (mục lục nổi, hỏi phản hồi cuối bài...) thường nằm ngay
    // trong <main>/<article> dưới dạng <div> trần -- JUNK_SELECTOR theo tag
    // không bắt được. So khớp NGUYÊN VẸN cả khối (sau khi bỏ tiền tố heading
    // "#+ " và hạ thường) nên không đụng nội dung thật trừ khi cả khối chỉ
    // có đúng câu này -- rủi ro false-positive gần như bằng 0.
    private static final Set<String> BOILERPLATE_EXACT = Set.of(
            "table of contents",
            "did this answer your question?",
            "was this article helpful?",
            "print this article",
            "share this article",
            "back to top"
    );

    // Tag nào coi là "khối" (buộc phải tách block riêng / đệ quy vào bên
    // trong) -- phân biệt với tag "khối bọc" chỉ chứa nội dung nội tuyến
    // (text + <a>/<b>/<span>...), trường hợp đó phải gộp thành 1 đoạn duy
    // nhất qua inlineText() chứ không được đệ quy (nếu không sẽ rơi mất
    // phần text nằm ngoài các thẻ con nội tuyến).
    private static final Set<String> BLOCK_TAGS = Set.of(
            "div", "section", "article", "header", "footer", "aside", "nav",
            "p", "ul", "ol", "table", "pre", "blockquote", "form",
            "h1", "h2", "h3", "h4", "h5", "h6"
    );

    public static String toMarkdown(Document doc) {
        Element root = selectContentRoot(doc);
        root.select(JUNK_SELECTOR).remove();

        List<String> blocks = new ArrayList<>();
        collectBlocks(root, blocks);
        blocks.removeIf(HtmlContentExtractor::isBoilerplate);
        return String.join("\n\n", blocks).trim();
    }

    private static boolean isBoilerplate(String block) {
        String normalized = block.replaceFirst("^#+\\s*", "").trim().toLowerCase();
        return BOILERPLATE_EXACT.contains(normalized);
    }

    private static Element selectContentRoot(Document doc) {
        for (String selector : CONTENT_SELECTORS) {
            Element el = doc.selectFirst(selector);
            if (el != null) {
                return el;
            }
        }
        return doc.body();
    }

    private static void collectBlocks(Element parent, List<String> blocks) {
        for (Element child : parent.children()) {
            collectBlock(child, blocks);
        }
    }

    private static void collectBlock(Element el, List<String> blocks) {
        switch (el.tagName()) {
            case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                int level = Character.getNumericValue(el.tagName().charAt(1));
                addIfNotBlank(blocks, "#".repeat(level) + " " + inlineText(el));
            }
            case "p" -> addIfNotBlank(blocks, inlineText(el));
            case "ul", "ol" -> {
                List<String> items = new ArrayList<>();
                for (Element li : el.children()) {
                    if ("li".equals(li.tagName())) {
                        String text = inlineText(li);
                        if (!text.isBlank()) {
                            items.add("- " + text);
                        }
                    }
                }
                if (!items.isEmpty()) {
                    blocks.add(String.join("\n", items));
                }
            }
            case "pre" -> {
                String code = el.text();
                if (!code.isBlank()) {
                    blocks.add("```\n" + code + "\n```");
                }
            }
            case "table" -> {
                String rendered = renderTable(el);
                if (!rendered.isBlank()) {
                    blocks.add(rendered);
                }
            }
            default -> {
                // Không phải tag khối "biết chuyển" -- ví dụ <div>/<section>
                // bọc ngoài. Nếu bên trong có ít nhất 1 con thuộc BLOCK_TAGS
                // thì đệ quy tiếp (khối bọc thuần cấu trúc); nếu không, coi
                // cả element này là 1 đoạn văn nội tuyến (khối bọc quanh
                // text + <a>/<b>/<span> lẫn lộn -- đệ quy ở đây sẽ chỉ nhặt
                // được <a> mà bỏ mất phần text tự do xen giữa).
                boolean hasBlockChild = el.children().stream().anyMatch(c -> BLOCK_TAGS.contains(c.tagName()));
                if (hasBlockChild) {
                    collectBlocks(el, blocks);
                } else {
                    addIfNotBlank(blocks, inlineText(el));
                }
            }
        }
    }

    private static String renderTable(Element table) {
        List<String> rows = new ArrayList<>();
        for (Element tr : table.select("tr")) {
            List<String> cells = new ArrayList<>();
            for (Element cell : tr.select("> th, > td")) {
                cells.add(inlineText(cell));
            }
            if (!cells.isEmpty()) {
                rows.add("| " + String.join(" | ", cells) + " |");
            }
        }
        return String.join("\n", rows);
    }

    // Gom text + <a> (chuyển [text](abs:href)) trong phạm vi 1 khối (p/li/
    // heading/ô bảng...) thành 1 dòng phẳng. abs:href tự resolve URL tương
    // đối theo baseUri đã truyền lúc Jsoup.parse() (KnowledgeSourceService
    // .java) -- không tự ghép chuỗi URL ở đây.
    private static String inlineText(Node node) {
        StringBuilder sb = new StringBuilder();
        appendInline(node, sb);
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    private static void appendInline(Node node, StringBuilder sb) {
        if (node instanceof TextNode textNode) {
            sb.append(textNode.text());
            return;
        }
        if (!(node instanceof Element el)) {
            return;
        }
        switch (el.tagName()) {
            case "a" -> {
                String href = el.attr("abs:href");
                String text = el.text().trim();
                if (href.isBlank() || text.isBlank()) {
                    sb.append(text);
                } else {
                    sb.append('[').append(text).append("](").append(href).append(')');
                }
            }
            case "br" -> sb.append(' ');
            case "script", "style" -> { // đã remove() ở toMarkdown(), phòng gọi trực tiếp inlineText() nơi khác
            }
            default -> {
                for (Node child : el.childNodes()) {
                    appendInline(child, sb);
                }
            }
        }
    }

    private static void addIfNotBlank(List<String> blocks, String text) {
        if (text != null && !text.isBlank()) {
            blocks.add(text);
        }
    }
}
