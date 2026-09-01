package iuh.fit.knowledgeservice.service.connector;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Giai đoạn B4 -- test 2 helper tĩnh không phụ thuộc bean (SafeHttpFetcher,
// SourceContentUpserter... không liên quan gì tới trích tiêu đề/encode path).
class GithubConnectorTest {

    @Test
    void extractTitle_usesFirstMarkdownHeading() {
        String body = "some intro line\n# Getting Started\nmore text here";
        assertEquals("Getting Started", GithubConnector.extractTitle(body, "docs/a.md"));
    }

    @Test
    void extractTitle_fallsBackToFileNameWithoutExtension_whenNoHeading() {
        assertEquals("getting-started", GithubConnector.extractTitle("no heading here", "docs/getting-started.md"));
    }

    @Test
    void extractTitle_fallsBackToFileName_whenNoDirectory() {
        assertEquals("readme", GithubConnector.extractTitle("no heading", "readme.md"));
    }

    @Test
    void encodePath_preservesSlashes_encodesSegmentsIndividually() {
        assertEquals("docs/getting%20started.md", GithubConnector.encodePath("docs/getting started.md"));
    }

    @Test
    void encodePath_singleSegmentNoSlash() {
        assertEquals("readme.md", GithubConnector.encodePath("readme.md"));
    }
}
