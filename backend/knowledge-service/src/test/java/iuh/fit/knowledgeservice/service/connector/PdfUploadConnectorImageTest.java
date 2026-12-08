package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.KnowledgePdfStorage;
import iuh.fit.knowledgeservice.service.media.MediaLimits;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.MirroredMedia;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PdfUploadConnectorImageTest {

    @Mock
    private SourceContentUpserter upserter;
    @Mock
    private KnowledgeSourceRepository sourceRepository;
    @Mock
    private KnowledgePdfStorage pdfStorage;
    @Mock
    private MediaMirrorService mediaMirrorService;

    private PdfUploadConnector connector() {
        MediaLimits limits = new MediaLimits(5L * 1024 * 1024, 30, 100, List.of("image/png"));
        return new PdfUploadConnector(upserter, sourceRepository, pdfStorage, mediaMirrorService, limits);
    }

    private static KnowledgeSource source() {
        return KnowledgeSource.builder().id("src-1").tenantId("t1").name("Sổ tay")
                .connectorKind(ConnectorKind.PDF_UPLOAD)
                .config("{\"fileUrl\":\"https://s3/original.pdf\"}")
                .build();
    }

    private static BufferedImage randomImage(int width, int height, long seed) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(seed);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                image.setRGB(x, y, random.nextInt(0xFFFFFF));
            }
        }
        return image;
    }

    private static byte[] onePagePdfWithImage(String text, BufferedImage image) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                cs.beginText();
                cs.setFont(font, 12);
                cs.newLineAtOffset(50, 750);
                cs.showText(text);
                cs.endText();
                if (image != null) {
                    PDImageXObject xObject = LosslessFactory.createFromImage(doc, image);
                    cs.drawImage(xObject, 10, 10, image.getWidth(), image.getHeight());
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    /** Builds one page per entry; a null text gives an image-only page, a null image a text-only page. */
    private static byte[] pdfWithPages(String[] texts, BufferedImage[] images) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (int i = 0; i < texts.length; i++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    if (texts[i] != null) {
                        cs.beginText();
                        cs.setFont(font, 12);
                        cs.newLineAtOffset(50, 750);
                        cs.showText(texts[i]);
                        cs.endText();
                    }
                    if (images[i] != null) {
                        PDImageXObject xObject = LosslessFactory.createFromImage(doc, images[i]);
                        cs.drawImage(xObject, 10, 10, images[i].getWidth(), images[i].getHeight());
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private String syncAndCaptureBody(byte[] pdfBytes) throws Exception {
        when(pdfStorage.read(eq("t1"), anyString())).thenReturn(pdfBytes);
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(),
                eq(true))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source(), new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("u1"), any(), eq("https://s3/original.pdf"), eq("Sổ tay"),
                bodyCaptor.capture(), eq(true));
        return bodyCaptor.getValue();
    }

    @Test
    void mirroredImage_staysInsideItsOwnPageSection() throws Exception {
        byte[] pdfBytes = pdfWithPages(
                new String[] {"Page one content", "Page two content"},
                new BufferedImage[] {randomImage(200, 200, 1), null});
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-1")))
                .thenReturn(new MirroredMedia("asset-1", "https://s3/mirrored.png"));

        String body = syncAndCaptureBody(pdfBytes);

        String image = "![](/api/v1/knowledge/media/asset-1)";
        assertTrue(body.contains(image), "phải chèn media proxy URL, không làm lộ storage URL:\n" + body);
        assertTrue(body.indexOf("Page one content") < body.indexOf(image),
                "ảnh phải nằm sau văn bản của trang:\n" + body);
        assertTrue(body.indexOf(image) < body.indexOf("## PDF page 2"),
                "ảnh trang 1 không được bị đẩy xuống trang sau:\n" + body);
        assertTrue(body.contains("Page two content"), "văn bản trang sau không được mất:\n" + body);
        assertFalse(body.contains("Ảnh trang"), "không còn dòng chú thích thừa:\n" + body);
    }

    @Test
    void imageOnlyPage_stillGetsItsPageHeading() throws Exception {
        byte[] pdfBytes = pdfWithPages(
                new String[] {"Intro text", null, "Closing text"},
                new BufferedImage[] {null, randomImage(200, 200, 5), null});
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-2")))
                .thenReturn(new MirroredMedia("asset-2", "https://s3/mirrored.png"));

        String body = syncAndCaptureBody(pdfBytes);

        String image = "![](/api/v1/knowledge/media/asset-2)";
        assertTrue(body.contains("## PDF page 2\n\n" + image), "trang chỉ có ảnh vẫn phải có heading:\n" + body);
        assertTrue(body.indexOf(image) < body.indexOf("## PDF page 3"), body);
    }

    @Test
    void mirrorFails_imageSkipped_bodyUnchanged() throws Exception {
        byte[] pdfBytes = onePagePdfWithImage("Page one content", randomImage(200, 200, 2));
        when(pdfStorage.read(eq("t1"), anyString())).thenReturn(pdfBytes);
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-1")))
                .thenReturn(null);
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(),
                eq(true))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source(), new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("u1"), any(), eq("https://s3/original.pdf"), eq("Sổ tay"),
                bodyCaptor.capture(), eq(true));
        String body = bodyCaptor.getValue();
        assertFalse(body.contains("!["), "mirror lỗi thì không được thêm ảnh nào:\n" + body);
        assertTrue(body.contains("Page one content"), body);
    }

    @Test
    void afterMirroring_linksAssetToTheSavedContent() throws Exception {
        byte[] pdfBytes = onePagePdfWithImage("Page one content", randomImage(200, 200, 3));
        when(pdfStorage.read(eq("t1"), anyString())).thenReturn(pdfBytes);
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-1")))
                .thenReturn(new MirroredMedia("asset-1", "https://s3/mirrored.png"));
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(),
                eq(true))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);
        when(upserter.findContentId("t1", "src-1", "https://s3/original.pdf"))
                .thenReturn(java.util.Optional.of("content-1"));

        connector().sync("run-1", "t1", "u1", source(), new SourceSyncRunService.RunCounters());

        verify(mediaMirrorService).linkAssets("content-1", List.of("asset-1"));
        verify(sourceRepository).updateLastContentId("src-1", "t1", "content-1");
    }

    @Test
    void mirrorFails_stillResolvesContentIdButDoesNotLinkAssets() throws Exception {
        byte[] pdfBytes = onePagePdfWithImage("Page one content", randomImage(200, 200, 4));
        when(pdfStorage.read(eq("t1"), anyString())).thenReturn(pdfBytes);
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-1")))
                .thenReturn(null);
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(),
                eq(true))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source(), new SourceSyncRunService.RunCounters());

        verify(upserter).findContentId("t1", "src-1", "https://s3/original.pdf");
        verify(mediaMirrorService, org.mockito.Mockito.never()).linkAssets(any(), any());
    }
}
