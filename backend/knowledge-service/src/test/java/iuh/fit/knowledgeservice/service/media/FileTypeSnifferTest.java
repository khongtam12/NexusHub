package iuh.fit.knowledgeservice.service.media;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class FileTypeSnifferTest {

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void recognisesPreviewableFormatsByContent() {
        assertThat(FileTypeSniffer.detect("guide.pdf", ascii("%PDF-1.7\n..."))).isEqualTo(FileTypeSniffer.PDF);
        assertThat(FileTypeSniffer.detect("a.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0}))
                .isEqualTo("image/png");
        assertThat(FileTypeSniffer.detect("a.jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}))
                .isEqualTo("image/jpeg");
        assertThat(FileTypeSniffer.detect("a.gif", ascii("GIF89a....."))).isEqualTo("image/gif");
        assertThat(FileTypeSniffer.detect("a.webp", ascii("RIFF\0\0\0\0WEBPVP8 "))).isEqualTo("image/webp");
        assertThat(FileTypeSniffer.detect("notes.txt", "Ghi chú tiếng Việt\n".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(FileTypeSniffer.TEXT);
    }

    @Test
    void ignoresTheNameWhenTheBytesDisagree() {
        assertThat(FileTypeSniffer.detect("invoice.pdf", ascii("<html><script>alert(1)</script></html>")))
                .isEqualTo(FileTypeSniffer.OCTET_STREAM);
        assertThat(FileTypeSniffer.detect("photo.png", ascii("not really an image")))
                .isEqualTo(FileTypeSniffer.OCTET_STREAM);
    }

    @Test
    void textNeedsTxtExtensionAndCleanUtf8() {
        assertThat(FileTypeSniffer.detect("page.md", ascii("# Title"))).isEqualTo(FileTypeSniffer.OCTET_STREAM);
        assertThat(FileTypeSniffer.detect("data.txt", new byte[]{'a', 0, 'b'})).isEqualTo(FileTypeSniffer.OCTET_STREAM);
        assertThat(FileTypeSniffer.detect("latin1.txt", new byte[]{'c', 'a', 'f', (byte) 0xE9}))
                .isEqualTo(FileTypeSniffer.OCTET_STREAM);
    }

    @Test
    void officeAndOtherFormatsAreDownloadOnly() {
        byte[] zipHeader = {'P', 'K', 3, 4, 0, 0};
        assertThat(FileTypeSniffer.detect("report.docx", zipHeader)).isEqualTo(FileTypeSniffer.OCTET_STREAM);
        assertThat(FileTypeSniffer.detect("empty.pdf", new byte[0])).isEqualTo(FileTypeSniffer.OCTET_STREAM);
        assertThat(FileTypeSniffer.isPreviewable(FileTypeSniffer.OCTET_STREAM)).isFalse();
        assertThat(FileTypeSniffer.isPreviewable(FileTypeSniffer.PDF)).isTrue();
        assertThat(FileTypeSniffer.isPreviewable(null)).isFalse();
    }

    @Test
    void blocksExecutableAndScriptableExtensions_evenWhenDisguised() {
        assertThat(FileTypeSniffer.isBlocked("setup.exe")).isTrue();
        assertThat(FileTypeSniffer.isBlocked("page.HTML")).isTrue();
        assertThat(FileTypeSniffer.isBlocked("logo.svg")).isTrue();
        assertThat(FileTypeSniffer.isBlocked("report.pdf.exe")).isTrue();
        assertThat(FileTypeSniffer.isBlocked("trick.exe. ")).isTrue();

        assertThat(FileTypeSniffer.isBlocked("report.pdf")).isFalse();
        assertThat(FileTypeSniffer.isBlocked("slides.pptx")).isFalse();
        assertThat(FileTypeSniffer.isBlocked("README")).isFalse();
    }

    @Test
    void kindGroupsExtensionsForIcons() {
        assertThat(FileTypeSniffer.kind("a.PDF")).isEqualTo("pdf");
        assertThat(FileTypeSniffer.kind("a.docx")).isEqualTo("doc");
        assertThat(FileTypeSniffer.kind("a.csv")).isEqualTo("sheet");
        assertThat(FileTypeSniffer.kind("a.pptx")).isEqualTo("slide");
        assertThat(FileTypeSniffer.kind("a.zip")).isEqualTo("archive");
        assertThat(FileTypeSniffer.kind("a.unknown")).isEqualTo("other");
        assertThat(FileTypeSniffer.kind(null)).isEqualTo("other");
    }
}
