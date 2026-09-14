package iuh.fit.knowledgeservice.service.connector;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GithubMarkdownRewriterTest {

    @Test
    void resolveRepoPath_dotSlash_resolvesRelativeToFileDirectory() {
        assertEquals("docs/a.png", GithubMarkdownRewriter.resolveRepoPath("docs/guide.md", "./a.png"));
    }

    @Test
    void resolveRepoPath_dotDotSlash_goesUpOneDirectory() {
        assertEquals("img/a.png", GithubMarkdownRewriter.resolveRepoPath("docs/guide.md", "../img/a.png"));
    }

    @Test
    void resolveRepoPath_leadingSlash_treatedAsRepoRoot() {
        assertEquals("abs/a.png", GithubMarkdownRewriter.resolveRepoPath("docs/guide.md", "/abs/a.png"));
    }

    @Test
    void resolveRepoPath_bareFilename_resolvesRelativeToFileDirectory() {
        assertEquals("docs/sub/a.png", GithubMarkdownRewriter.resolveRepoPath("docs/sub/guide.md", "a.png"));
    }

    @Test
    void resolveRepoPath_fileAtRepoRoot_bareFilenameStaysAtRoot() {
        assertEquals("a.png", GithubMarkdownRewriter.resolveRepoPath("guide.md", "a.png"));
    }

    @Test
    void findImageReferences_absoluteUrlKeptUntouched() {
        String markdown = "![logo](https://cdn.example.com/logo.png)";
        List<GithubMarkdownRewriter.ImageReference> refs =
                GithubMarkdownRewriter.findImageReferences(markdown, "docs/guide.md");

        assertEquals(1, refs.size());
        assertEquals("https://cdn.example.com/logo.png", refs.get(0).reference());
        assertNull(refs.get(0).repoPath(), "URL tuyệt đối phải để nguyên, không có repoPath");
    }

    @Test
    void findImageReferences_relativeMarkdownImage() {
        String markdown = "Xem hình:\n\n![Bước 1](./img/step1.png)";
        List<GithubMarkdownRewriter.ImageReference> refs =
                GithubMarkdownRewriter.findImageReferences(markdown, "docs/guide.md");

        assertEquals(1, refs.size());
        assertEquals("./img/step1.png", refs.get(0).reference());
        assertEquals("docs/img/step1.png", refs.get(0).repoPath());
    }

    @Test
    void findImageReferences_htmlImgSrc() {
        String markdown = "<img src=\"../assets/a.png\" alt=\"A\">";
        List<GithubMarkdownRewriter.ImageReference> refs =
                GithubMarkdownRewriter.findImageReferences(markdown, "docs/guide.md");

        assertEquals(1, refs.size());
        assertEquals("assets/a.png", refs.get(0).repoPath());
    }

    @Test
    void rewriteBlobLinksToRaw_convertsToRawGithubusercontent() {
        String markdown = "![screenshot](https://github.com/octocat/hello-world/blob/main/img/a.png)";

        String rewritten = GithubMarkdownRewriter.rewriteBlobLinksToRaw(markdown);

        assertTrue(rewritten.contains("https://raw.githubusercontent.com/octocat/hello-world/main/img/a.png"),
                "link blob phải đổi thành raw.githubusercontent.com:\n" + rewritten);
        assertTrue(rewritten.contains("![screenshot]("), "chỉ đổi URL, giữ nguyên phần còn lại của markdown");
    }

    @Test
    void rewriteBlobLinksToRaw_leavesNonBlobUrlsUntouched() {
        String markdown = "![logo](https://cdn.example.com/logo.png)";

        assertEquals(markdown, GithubMarkdownRewriter.rewriteBlobLinksToRaw(markdown));
    }

    @Test
    void toRawUrl_buildsExpectedUrl() {
        assertEquals("https://raw.githubusercontent.com/octocat/hello-world/main/docs/img/a.png",
                GithubMarkdownRewriter.toRawUrl("octocat", "hello-world", "main", "docs/img/a.png"));
    }
}
