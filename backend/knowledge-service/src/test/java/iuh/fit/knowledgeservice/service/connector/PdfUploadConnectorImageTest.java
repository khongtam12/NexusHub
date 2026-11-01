package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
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
    private SafeHttpFetcher fetcher;
    @Mock
    private MediaMirrorService mediaMirrorService;

    private PdfUploadConnector connector() {
        MediaLimits limits = new MediaLimits(5L * 1024 * 1024, 30, 100, List.of("image/png"));
        return new PdfUploadConnector(upserter, sourceRepository, fetcher, mediaMirrorService, limits);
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

    @Test
    void mirroredImage_appendedAtEndWithPageCaption() throws Exception {
        byte[] pdfBytes = onePagePdfWithImage("Page one content", randomImage(200, 200, 1));
        when(fetcher.fetchBytes("https://s3/original.pdf")).thenReturn(pdfBytes);
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-1")))
                .thenReturn(new MirroredMedia("asset-1", "https://s3/mirrored.png"));
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(),
                eq(true))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source(), new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("u1"), any(), eq("https://s3/original.pdf"), eq("Sổ tay"),
                bodyCaptor.capture(), eq(true));
        String body = bodyCaptor.getValue();
        assertTrue(body.contains("Page one content"), "văn bản gốc không được mất:\n" + body);
        assertTrue(body.contains("(Ảnh trang 1)"), "phải có chú thích trang:\n" + body);
        assertTrue(body.contains("![](/api/v1/knowledge/media/asset-1)"),
                "phải chèn media proxy URL, không làm lộ storage URL:\n" + body);
        assertTrue(body.indexOf("Page one content") < body.indexOf("(Ảnh trang 1)"),
                "ảnh phải nằm SAU văn bản, không xen giữa:\n" + body);
    }

    @Test
    void mirrorFails_imageSkipped_bodyUnchanged() throws Exception {
        byte[] pdfBytes = onePagePdfWithImage("Page one content", randomImage(200, 200, 2));
        when(fetcher.fetchBytes("https://s3/original.pdf")).thenReturn(pdfBytes);
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-1")))
                .thenReturn(null);
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(),
                eq(true))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source(), new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("u1"), any(), eq("https://s3/original.pdf"), eq("Sổ tay"),
                bodyCaptor.capture(), eq(true));
        String body = bodyCaptor.getValue();
        assertFalse(body.contains("Ảnh trang"), "mirror lỗi thì không được thêm chú thích/ảnh nào:\n" + body);
    }

    @Test
    void afterMirroring_linksAssetToTheSavedContent() throws Exception {
        byte[] pdfBytes = onePagePdfWithImage("Page one content", randomImage(200, 200, 3));
        when(fetcher.fetchBytes("https://s3/original.pdf")).thenReturn(pdfBytes);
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
        when(fetcher.fetchBytes("https://s3/original.pdf")).thenReturn(pdfBytes);
        when(mediaMirrorService.mirrorBytes(eq("t1"), eq("src-1"), any(), eq("image/png"), eq("pdf-page-1")))
                .thenReturn(null);
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(),
                eq(true))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source(), new SourceSyncRunService.RunCounters());

        verify(upserter).findContentId("t1", "src-1", "https://s3/original.pdf");
        verify(mediaMirrorService, org.mockito.Mockito.never()).linkAssets(any(), any());
    }
}
