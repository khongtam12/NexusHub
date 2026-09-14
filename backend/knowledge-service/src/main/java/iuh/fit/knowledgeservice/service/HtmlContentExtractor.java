package iuh.fit.knowledgeservice.service;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class HtmlContentExtractor {
    private HtmlContentExtractor() {
    }

    public record ExtractResult(String markdown, List<String> imageUrls, int selfHostedVideoCount) {
    }

    private static final Pattern MARKDOWN_IMAGE = Pattern.compile("!\\[[^]]*]\\(([^)]+)\\)");

    public static ExtractResult extract(Document doc) {
        String markdown = toMarkdown(doc);
        List<String> imageUrls = new ArrayList<>();
        Matcher matcher = MARKDOWN_IMAGE.matcher(markdown);
        while (matcher.find()) {
            imageUrls.add(matcher.group(1));
        }
        return new ExtractResult(markdown, imageUrls, countSelfHostedVideos(doc));
    }

    private static int countSelfHostedVideos(Document doc) {
        int count = 0;
        for (Element video : doc.select("video")) {
            boolean hasSrc = !video.attr("src").isBlank() || !video.select("source[src]").isEmpty();
            if (hasSrc) {
                count++;
            }
        }
        return count;
    }

    private static final String[] OG_VIDEO_PROPERTIES = {"og:video:secure_url", "og:video:url", "og:video"};

    public static String extractOgVideoEmbed(Document doc) {
        for (String property : OG_VIDEO_PROPERTIES) {
            Element meta = doc.selectFirst("meta[property=" + property + "]");
            if (meta == null) {
                continue;
            }
            String embed = VideoEmbedNormalizer.normalize(meta.attr("content"));
            if (embed != null) {
                return embed;
            }
        }
        return null;
    }

    private static final String[] CONTENT_SELECTORS = {
            "main", "article", "[role=main]", "#content", ".content", ".markdown-body"
    };

    private static final String JUNK_SELECTOR =
            "script,style,nav,footer,header,aside,form,noscript,svg,button";

    private static final Set<String> BOILERPLATE_EXACT = Set.of(
            "table of contents",
            "did this answer your question?",
            "was this article helpful?",
            "print this article",
            "share this article",
            "back to top"
    );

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
        String facadeVideoId = el.attr("data-video-id").trim();
        if (!facadeVideoId.isBlank()) {
            blocks.add(videoFence("youtube:" + facadeVideoId));
            return;
        }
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
            case "iframe" -> {
                String src = el.attr("abs:src");
                if (src.isBlank()) {
                    src = el.attr("abs:data-src");
                }
                String embed = VideoEmbedNormalizer.normalize(src);
                if (embed != null) {
                    blocks.add(videoFence(embed));
                }
            }
            default -> {
                boolean hasBlockChild = el.children().stream()
                        .anyMatch(c -> BLOCK_TAGS.contains(c.tagName()) || "iframe".equals(c.tagName()));
                if (hasBlockChild) {
                    collectBlocks(el, blocks);
                } else {
                    addIfNotBlank(blocks, inlineText(el));
                }
            }
        }
    }

    private static String videoFence(String embed) {
        return "```video\n" + embed + "\n```";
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
                if (text.isBlank()) {
                    for (Node child : el.childNodes()) {
                        appendInline(child, sb);
                    }
                } else if (href.isBlank()) {
                    sb.append(text);
                } else {
                    sb.append('[').append(text).append("](").append(href).append(')');
                }
            }
            case "br" -> sb.append(' ');
            case "script", "style" -> {
            }
            case "video" -> {
            }
            case "img" -> {
                String src = resolveImageSrc(el);
                if (src != null && !src.isBlank()) {
                    String alt = el.attr("alt").trim().replaceAll("\\s+", " ");
                    sb.append("![").append(alt).append("](").append(src).append(')');
                }
            }
            default -> {
                for (Node child : el.childNodes()) {
                    appendInline(child, sb);
                }
            }
        }
    }

    private static String resolveImageSrc(Element el) {
        String src = el.attr("abs:data-src");
        if (!src.isBlank()) {
            return src;
        }
        src = el.attr("abs:data-lazy-src");
        if (!src.isBlank()) {
            return src;
        }
        src = el.attr("abs:src");
        if (!src.isBlank()) {
            return src;
        }
        String srcset = el.attr("srcset");
        if (!srcset.isBlank()) {
            String firstCandidate = srcset.split(",")[0].trim().split("\\s+")[0];
            return resolveAgainstBase(el.baseUri(), firstCandidate);
        }
        return null;
    }

    private static String resolveAgainstBase(String baseUri, String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        try {
            return java.net.URI.create(baseUri).resolve(trimmed).toString();
        } catch (Exception e) {
            return trimmed;
        }
    }

    private static void addIfNotBlank(List<String> blocks, String text) {
        if (text != null && !text.isBlank()) {
            blocks.add(text);
        }
    }
}
