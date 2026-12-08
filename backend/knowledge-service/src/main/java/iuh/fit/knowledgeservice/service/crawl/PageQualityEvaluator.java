package iuh.fit.knowledgeservice.service.crawl;

import iuh.fit.knowledgeservice.model.QualityReason;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides whether a crawled page holds knowledge worth keeping. Judges what was downloaded, never the
 * domain: sign-in walls, JavaScript-only shells, bot challenges, near-empty pages and duplicates are
 * recognised by generic signals so the check works for any site.
 *
 * <p>Use in two steps because {@code HtmlContentExtractor.extract} strips forms, headers and scripts from
 * the document: call {@link #readSignals(Document)} on the untouched document first, extract, then
 * {@link #evaluate}.
 */
@Component
public class PageQualityEvaluator {

    public enum Verdict { ACCEPT, SUSPECT, REJECT }

    public record Result(Verdict verdict, QualityReason reason, int wordCount) {
        static Result accept(int words) {
            return new Result(Verdict.ACCEPT, null, words);
        }

        static Result suspect(QualityReason reason, int words) {
            return new Result(Verdict.SUSPECT, reason, words);
        }

        static Result reject(QualityReason reason, int words) {
            return new Result(Verdict.REJECT, reason, words);
        }
    }

    /** Structural facts read from the raw document before extraction mutates it. */
    public record PageSignals(String title, boolean hasPasswordInput, boolean noscriptAsksForJs,
            boolean hasEmptyAppMount, boolean hasCaptcha) {
    }

    public static final int DEFAULT_REJECT_WORDS = 20;
    public static final int DEFAULT_MIN_WORDS = 80;
    public static final double DEFAULT_MAX_LINK_DENSITY = 0.6;

    private static final Set<String> AUTH_PATH_SEGMENTS = Set.of(
            "login", "log-in", "signin", "sign-in", "sign_in", "auth", "authenticate", "sso", "checkpoint");

    private static final String[] BOT_CHALLENGE_TITLES = {
            "just a moment", "attention required", "access denied", "are you a robot", "are you human",
            "verify you are human", "verifying you are human", "security check", "ddos protection",
            "bot verification", "please wait while we verify"
    };

    private static final String CAPTCHA_SELECTOR =
            "#challenge-form, #cf-challenge-running, .cf-turnstile, .g-recaptcha, .h-captcha, "
                    + "iframe[src*=captcha], iframe[src*=challenges.cloudflare.com]";

    private static final String APP_MOUNT_SELECTOR = "#root, #app, #__next, #__nuxt, [data-reactroot], app-root";

    private static final Pattern JS_REQUIRED_TEXT =
            Pattern.compile("(enable|turn on|bật)\\s+javascript|javascript\\s+(is\\s+)?(required|disabled)",
                    Pattern.CASE_INSENSITIVE);

    /** A page that refuses the crawler's "browser" instead of showing content. */
    private static final Pattern UNSUPPORTED_BROWSER_TEXT =
            Pattern.compile("browser\s+(is\s+)?not\s+supported|unsupported\s+browser"
                            + "|(update|upgrade)\s+your\s+browser",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern VIDEO_FENCE = Pattern.compile("```video\\n.*?\\n```", Pattern.DOTALL);
    private static final Pattern CODE_FENCE_MARKER = Pattern.compile("```\\w*");
    private static final Pattern MARKDOWN_IMAGE = Pattern.compile("!\\[[^]]*]\\([^)]*\\)");
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[([^]]*)]\\([^)]*\\)");
    private static final Pattern LINE_PREFIX = Pattern.compile("(?m)^\\s*(#+|-|\\|)\\s*");
    private static final Pattern CJK = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}]");

    private final int rejectWords;
    private final int minWords;
    private final double maxLinkDensity;

    public PageQualityEvaluator(
            @Value("${app.crawl.quality.reject-words:" + DEFAULT_REJECT_WORDS + "}") int rejectWords,
            @Value("${app.crawl.quality.min-words:" + DEFAULT_MIN_WORDS + "}") int minWords,
            @Value("${app.crawl.quality.max-link-density:" + DEFAULT_MAX_LINK_DENSITY + "}") double maxLinkDensity) {
        this.rejectWords = rejectWords;
        this.minWords = Math.max(minWords, rejectWords);
        this.maxLinkDensity = maxLinkDensity;
    }

    public static PageQualityEvaluator withDefaults() {
        return new PageQualityEvaluator(DEFAULT_REJECT_WORDS, DEFAULT_MIN_WORDS, DEFAULT_MAX_LINK_DENSITY);
    }

    public static PageSignals readSignals(Document rawDoc) {
        boolean noscriptAsksForJs = rawDoc.select("noscript").stream()
                .anyMatch(el -> JS_REQUIRED_TEXT.matcher(el.text() + " " + el.html()).find());
        boolean hasEmptyAppMount = rawDoc.select(APP_MOUNT_SELECTOR).stream()
                .anyMatch(el -> el.text().isBlank());
        return new PageSignals(
                rawDoc.title(),
                !rawDoc.select("input[type=password]").isEmpty(),
                noscriptAsksForJs,
                hasEmptyAppMount,
                !rawDoc.select(CAPTCHA_SELECTOR).isEmpty());
    }

    /**
     * @param seenBodyHashes hashes of pages already kept in this run; a page that passes the structural
     *                       checks adds its hash, so a later page with the same text is {@code DUPLICATE}
     */
    public Result evaluate(PageSignals signals, String requestedUrl, String finalUrl, String markdown,
            Set<String> seenBodyHashes) {
        String body = markdown == null ? "" : markdown;
        String plainText = toPlainText(body);
        int words = countWords(plainText);
        boolean thin = words < minWords;

        if (thin && looksLikeBotChallenge(signals)) {
            return Result.reject(QualityReason.BOT_CHALLENGE, words);
        }
        if (redirectedToSignIn(requestedUrl, finalUrl) || (thin && signals.hasPasswordInput())) {
            return Result.reject(QualityReason.LOGIN_REQUIRED, words);
        }
        if (thin && (signals.noscriptAsksForJs() || signals.hasEmptyAppMount()
                || UNSUPPORTED_BROWSER_TEXT.matcher(plainText).find())) {
            return Result.reject(QualityReason.JS_REQUIRED, words);
        }
        if (!body.isBlank() && seenBodyHashes != null
                && !seenBodyHashes.add(SourceContentUpserter.sha256(normalizeForHash(body, plainText)))) {
            return Result.reject(QualityReason.DUPLICATE, words);
        }
        if (words == 0) {
            return VIDEO_FENCE.matcher(body).find()
                    ? Result.suspect(QualityReason.VIDEO_ONLY, words)
                    : Result.reject(QualityReason.THIN_CONTENT, words);
        }
        if (words < rejectWords) {
            return Result.reject(QualityReason.THIN_CONTENT, words);
        }
        boolean linkHeavy = linkDensity(body, plainText) > maxLinkDensity;
        if (thin) {
            // A few words that are nearly all links is a footer or menu left over from an empty page.
            return linkHeavy
                    ? Result.reject(QualityReason.LINK_HEAVY, words)
                    : Result.suspect(QualityReason.THIN_CONTENT, words);
        }
        if (linkHeavy) {
            return Result.suspect(QualityReason.LINK_HEAVY, words);
        }
        return Result.accept(words);
    }

    private static boolean looksLikeBotChallenge(PageSignals signals) {
        if (signals.hasCaptcha()) {
            return true;
        }
        String title = signals.title() == null ? "" : signals.title().toLowerCase(Locale.ROOT);
        return Arrays.stream(BOT_CHALLENGE_TITLES).anyMatch(title::contains);
    }

    static boolean redirectedToSignIn(String requestedUrl, String finalUrl) {
        if (finalUrl == null || finalUrl.equals(requestedUrl)) {
            return false;
        }
        return hasAuthSegment(finalUrl) && !hasAuthSegment(requestedUrl);
    }

    private static boolean hasAuthSegment(String url) {
        if (url == null) {
            return false;
        }
        String path;
        try {
            path = URI.create(url).getPath();
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (path == null) {
            return false;
        }
        return Arrays.stream(path.toLowerCase(Locale.ROOT).split("/")).anyMatch(AUTH_PATH_SEGMENTS::contains);
    }

    /** Markdown reduced to the words a reader sees: no video blocks, images, link targets or syntax. */
    static String toPlainText(String markdown) {
        String text = VIDEO_FENCE.matcher(markdown).replaceAll(" ");
        text = MARKDOWN_IMAGE.matcher(text).replaceAll(" ");
        text = MARKDOWN_LINK.matcher(text).replaceAll("$1");
        text = CODE_FENCE_MARKER.matcher(text).replaceAll(" ");
        text = LINE_PREFIX.matcher(text).replaceAll("");
        return text.replace('|', ' ').replaceAll("\\s+", " ").trim();
    }

    /** Whitespace-separated words; scripts written without spaces (CJK) count two characters per word. */
    static int countWords(String plainText) {
        if (plainText.isBlank()) {
            return 0;
        }
        int words = 0;
        int cjkChars = 0;
        for (String token : plainText.split("\\s+")) {
            Matcher matcher = CJK.matcher(token);
            int cjkInToken = 0;
            while (matcher.find()) {
                cjkInToken++;
            }
            if (cjkInToken == 0) {
                words++;
            } else {
                cjkChars += cjkInToken;
                if (cjkInToken < token.length()) {
                    words++;
                }
            }
        }
        return words + (cjkChars + 1) / 2;
    }

    private static double linkDensity(String markdown, String plainText) {
        if (plainText.isEmpty()) {
            return 0;
        }
        String withoutImages = MARKDOWN_IMAGE.matcher(markdown).replaceAll(" ");
        Matcher matcher = MARKDOWN_LINK.matcher(withoutImages);
        int linkChars = 0;
        while (matcher.find()) {
            linkChars += matcher.group(1).replaceAll("\\s+", "").length();
        }
        int totalChars = plainText.replaceAll("\\s+", "").length();
        return totalChars == 0 ? 0 : (double) linkChars / totalChars;
    }

    /** Compares reader-visible text; a page without any (e.g. only a video) compares its raw markdown. */
    private static String normalizeForHash(String markdown, String plainText) {
        return plainText.isEmpty() ? markdown.trim() : plainText.toLowerCase(Locale.ROOT);
    }
}
