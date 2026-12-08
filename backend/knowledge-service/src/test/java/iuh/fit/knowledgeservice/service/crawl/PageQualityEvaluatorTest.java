package iuh.fit.knowledgeservice.service.crawl;

import iuh.fit.knowledgeservice.model.QualityReason;
import iuh.fit.knowledgeservice.service.HtmlContentExtractor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PageQualityEvaluatorTest {

    private static final String URL = "https://example.com/help/page";

    private final PageQualityEvaluator evaluator = PageQualityEvaluator.withDefaults();

    private PageQualityEvaluator.Result evaluateFixture(String fixture) throws IOException {
        return evaluateHtml(load(fixture), URL, URL, new HashSet<>());
    }

    private PageQualityEvaluator.Result evaluateHtml(String html, String requestedUrl, String finalUrl,
            Set<String> seen) {
        Document doc = Jsoup.parse(html, finalUrl);
        PageQualityEvaluator.PageSignals signals = PageQualityEvaluator.readSignals(doc);
        String markdown = HtmlContentExtractor.extract(doc).markdown();
        return evaluator.evaluate(signals, requestedUrl, finalUrl, markdown, seen);
    }

    private static String load(String fixture) throws IOException {
        try (InputStream in = PageQualityEvaluatorTest.class
                .getResourceAsStream("/html-fixtures/quality/" + fixture)) {
            assertThat(in).as("fixture %s", fixture).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void docsArticle_isAccepted_evenThoughHeaderLinksToSignIn() throws IOException {
        PageQualityEvaluator.Result result = evaluateFixture("docs-article.html");

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.ACCEPT);
        assertThat(result.reason()).isNull();
        assertThat(result.wordCount()).isGreaterThanOrEqualTo(PageQualityEvaluator.DEFAULT_MIN_WORDS);
    }

    @Test
    void loginWall_withPasswordField_isRejected() throws IOException {
        PageQualityEvaluator.Result result = evaluateFixture("login-wall.html");

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(result.reason()).isEqualTo(QualityReason.LOGIN_REQUIRED);
    }

    @Test
    void redirectToSignInPath_isRejectedEvenWithoutPasswordField() throws IOException {
        PageQualityEvaluator.Result result = evaluateHtml(load("docs-article.html"),
                "https://example.com/team/posts", "https://example.com/accounts/login?next=%2Fteam", new HashSet<>());

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(result.reason()).isEqualTo(QualityReason.LOGIN_REQUIRED);
    }

    @Test
    void redirectBetweenPagesThatAreBothAuthDocs_isNotTreatedAsSignInWall() {
        assertThat(PageQualityEvaluator.redirectedToSignIn(
                "https://example.com/docs/auth/overview", "https://example.com/docs/auth/overview/")).isFalse();
        assertThat(PageQualityEvaluator.redirectedToSignIn(
                "https://example.com/docs", "https://example.com/docs/getting-started")).isFalse();
        assertThat(PageQualityEvaluator.redirectedToSignIn(
                "https://example.com/docs", "https://example.com/signin")).isTrue();
    }

    @Test
    void javascriptShell_isRejected() throws IOException {
        PageQualityEvaluator.Result result = evaluateFixture("spa-shell.html");

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(result.reason()).isEqualTo(QualityReason.JS_REQUIRED);
    }

    @Test
    void botChallenge_isRejected() throws IOException {
        PageQualityEvaluator.Result result = evaluateFixture("bot-challenge.html");

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(result.reason()).isEqualTo(QualityReason.BOT_CHALLENGE);
    }

    @Test
    void shortPage_waitsForReview() throws IOException {
        PageQualityEvaluator.Result result = evaluateFixture("thin-page.html");

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.SUSPECT);
        assertThat(result.reason()).isEqualTo(QualityReason.THIN_CONTENT);
    }

    @Test
    void nearlyEmptyPage_isRejected() {
        PageQualityEvaluator.Result result = evaluateHtml(
                "<html><body><main><p>Cookie settings · Accept all</p></main></body></html>", URL, URL,
                new HashSet<>());

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(result.reason()).isEqualTo(QualityReason.THIN_CONTENT);
    }

    @Test
    void shortPageThatIsOnlyFooterLinks_isRejected() {
        PageQualityEvaluator.Result result = evaluateHtml("""
                <html><body><main>
                <a href="/about">About</a> <a href="/press">Press</a> <a href="/copyright">Copyright</a>
                <a href="/contact">Contact us</a> <a href="/creators">Creators</a> <a href="/ads">Advertise</a>
                <a href="/dev">Developers</a> <a href="/terms">Terms</a> <a href="/privacy">Privacy</a>
                <a href="/policy">Policy and Safety</a> <a href="/how">How it works</a>
                <a href="/new">Test new features</a> <a href="/ticket">Sunday Ticket</a>
                </main></body></html>""", URL, URL, new HashSet<>());

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(result.reason()).isEqualTo(QualityReason.LINK_HEAVY);
    }

    @Test
    void unsupportedBrowserNotice_isRejectedAsNeedingJavascript() {
        PageQualityEvaluator.Result result = evaluateHtml("""
                <html><body><main><h1>Browser not supported</h1>
                <p>We recommend using this app with one of the following browsers: Google Chrome,
                Mozilla Firefox, Microsoft Edge or Safari. Please update your browser to continue.</p>
                </main></body></html>""", URL, URL, new HashSet<>());

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(result.reason()).isEqualTo(QualityReason.JS_REQUIRED);
    }

    @Test
    void pageMadeMostlyOfLinks_waitsForReview() throws IOException {
        PageQualityEvaluator.Result result = evaluateFixture("link-directory.html");

        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.SUSPECT);
        assertThat(result.reason()).isEqualTo(QualityReason.LINK_HEAVY);
    }

    @Test
    void secondPageWithSameText_isDuplicate() throws IOException {
        Set<String> seen = new HashSet<>();
        String html = load("docs-article.html");

        PageQualityEvaluator.Result first = evaluateHtml(html, URL, URL, seen);
        PageQualityEvaluator.Result second = evaluateHtml(html, URL + "?ref=nav", URL + "?ref=nav", seen);

        assertThat(first.verdict()).isEqualTo(PageQualityEvaluator.Verdict.ACCEPT);
        assertThat(second.verdict()).isEqualTo(PageQualityEvaluator.Verdict.REJECT);
        assertThat(second.reason()).isEqualTo(QualityReason.DUPLICATE);
    }

    @Test
    void videoWithoutText_waitsForReview_andDifferentVideosAreNotDuplicates() {
        Set<String> seen = new HashSet<>();
        PageQualityEvaluator.PageSignals signals =
                new PageQualityEvaluator.PageSignals("Clip", false, false, false, false);

        PageQualityEvaluator.Result first = evaluator.evaluate(signals, URL, URL,
                "```video\nyoutube:abc123\n```", seen);
        PageQualityEvaluator.Result second = evaluator.evaluate(signals, URL + "2", URL + "2",
                "```video\nyoutube:xyz789\n```", seen);

        assertThat(first.verdict()).isEqualTo(PageQualityEvaluator.Verdict.SUSPECT);
        assertThat(first.reason()).isEqualTo(QualityReason.VIDEO_ONLY);
        assertThat(second.reason()).isEqualTo(QualityReason.VIDEO_ONLY);
    }

    @Test
    void longArticleWithCaptchaOrPasswordField_isStillAccepted() throws IOException {
        Document doc = Jsoup.parse(load("docs-article.html"), URL);
        doc.body().appendElement("div").addClass("g-recaptcha");
        doc.body().appendElement("input").attr("type", "password");
        PageQualityEvaluator.PageSignals signals = PageQualityEvaluator.readSignals(doc);
        String markdown = HtmlContentExtractor.extract(doc).markdown();

        PageQualityEvaluator.Result result = evaluator.evaluate(signals, URL, URL, markdown, new HashSet<>());

        assertThat(signals.hasCaptcha()).isTrue();
        assertThat(signals.hasPasswordInput()).isTrue();
        assertThat(result.verdict()).isEqualTo(PageQualityEvaluator.Verdict.ACCEPT);
    }

    @Test
    void countWords_ignoresMarkdownSyntaxAndCountsCjkByCharacters() {
        String plain = PageQualityEvaluator.toPlainText(
                "## Title\n\n- [Read the guide](https://x.y/g) now\n\n![logo](https://x.y/l.png)\n\n| a | b |");

        assertThat(plain).isEqualTo("Title Read the guide now a b");
        assertThat(PageQualityEvaluator.countWords(plain)).isEqualTo(7);
        assertThat(PageQualityEvaluator.countWords("这是一个测试")).isEqualTo(3);
        assertThat(PageQualityEvaluator.countWords("Đặt lại mật khẩu")).isEqualTo(4);
    }
}
