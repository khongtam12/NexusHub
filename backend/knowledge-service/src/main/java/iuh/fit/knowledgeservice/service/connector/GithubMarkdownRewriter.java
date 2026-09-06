package iuh.fit.knowledgeservice.service.connector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GithubMarkdownRewriter {
    private GithubMarkdownRewriter() {
    }

    private static final Pattern MARKDOWN_IMAGE = Pattern.compile("!\\[[^]]*]\\(([^)\\s]+)[^)]*\\)");
    private static final Pattern HTML_IMG_SRC =
            Pattern.compile("<img\\b[^>]*\\bsrc=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern GITHUB_BLOB_URL =
            Pattern.compile("https://github\\.com/([^/\\s]+)/([^/\\s]+)/blob/([^/\\s]+)/(\\S+)");

    public record ImageReference(String fullMatch, String reference, String repoPath) {
    }

    public static String rewriteBlobLinksToRaw(String markdown) {
        Matcher matcher = GITHUB_BLOB_URL.matcher(markdown);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String raw = "https://raw.githubusercontent.com/" + matcher.group(1) + "/" + matcher.group(2)
                    + "/" + matcher.group(3) + "/" + matcher.group(4);
            matcher.appendReplacement(result, Matcher.quoteReplacement(raw));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    public static List<ImageReference> findImageReferences(String markdown, String filePath) {
        List<ImageReference> refs = new ArrayList<>();
        collect(MARKDOWN_IMAGE, markdown, filePath, refs);
        collect(HTML_IMG_SRC, markdown, filePath, refs);
        return refs;
    }

    private static void collect(Pattern pattern, String markdown, String filePath, List<ImageReference> out) {
        Matcher matcher = pattern.matcher(markdown);
        while (matcher.find()) {
            String reference = matcher.group(1);
            boolean absolute = reference.startsWith("http://") || reference.startsWith("https://");
            out.add(new ImageReference(matcher.group(0), reference,
                    absolute ? null : resolveRepoPath(filePath, reference)));
        }
    }

    public static String resolveRepoPath(String filePath, String reference) {
        if (reference.startsWith("/")) {
            return normalize(reference.substring(1));
        }
        String dir = filePath.contains("/") ? filePath.substring(0, filePath.lastIndexOf('/')) : "";
        String combined = dir.isEmpty() ? reference : dir + "/" + reference;
        return normalize(combined);
    }

    private static String normalize(String path) {
        Deque<String> stack = new ArrayDeque<>();
        for (String segment : path.split("/")) {
            if (segment.isEmpty() || segment.equals(".")) {
                continue;
            }
            if (segment.equals("..")) {
                if (!stack.isEmpty()) {
                    stack.removeLast();
                }
                continue;
            }
            stack.addLast(segment);
        }
        return String.join("/", stack);
    }

    public static String toRawUrl(String owner, String repo, String branch, String repoPath) {
        return "https://raw.githubusercontent.com/" + owner + "/" + repo + "/" + branch + "/" + repoPath;
    }
}
