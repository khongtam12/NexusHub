package iuh.fit.knowledgeservice.service.connector;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Giai đoạn G3 (knowledge-w1-master-execution-plan-v1.0.md, Xác nhận #5) --
// dựng PDF thật bằng chính PDFBox (thư viện extractPdfText() dùng để đọc),
// không phải fixture .pdf tĩnh: dễ điều chỉnh khi cần thêm ca, và tránh
// commit 1 file nhị phân khó review.
//
// Giai đoạn B3 (knowledge-b3-source-connector-interface-plan-v0.1.md, D6) --
// di chuyển từ SourceSyncRunnerTest (cùng package "service") sang đây, theo
// extractPdfText() chuyển sang PdfUploadConnector. Nội dung 2 ca giữ y hệt.
class PdfUploadConnectorTest {

    private static final String HEADER = "ACME Corp - Internal Document";
    private static final String FOOTER = "Confidential - do not distribute";

    /** 3 trang, mỗi trang có header+footer lặp y hệt và 1 đoạn 2 dòng bị PDF ngắt giữa câu. */
    private static byte[] buildThreePagePdf() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            String[][] bodies = {
                    {"This report summarizes the quarterly performance across all", "regions and highlights key findings for stakeholders."},
                    {"The engineering team shipped three major releases during", "the quarter, each with zero critical incidents reported."},
                    {"Customer satisfaction scores improved steadily throughout", "the period, reaching an all-time high in the final month."}
            };
            for (String[] body : bodies) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                    cs.beginText();
                    cs.setFont(font, 12);
                    cs.newLineAtOffset(50, 750);
                    cs.showText(HEADER);
                    cs.newLineAtOffset(0, -40);
                    cs.showText(body[0]);
                    cs.newLineAtOffset(0, -20);
                    cs.showText(body[1]);
                    cs.newLineAtOffset(0, -650);
                    cs.showText(FOOTER);
                    cs.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void extractPdfText_stripsRepeatedHeaderFooter_andMergesWrappedLinesIntoParagraphs() throws IOException {
        String text = PdfUploadConnector.extractPdfText(buildThreePagePdf());

        assertFalse(text.contains(HEADER), "header lặp trên cả 3 trang phải bị lọc:\n" + text);
        assertFalse(text.contains(FOOTER), "footer lặp trên cả 3 trang phải bị lọc:\n" + text);

        // 2 dòng PDF ngắt giữa câu (dòng 1 không kết thúc bằng dấu câu) phải
        // được nối thành 1 đoạn, không còn là 2 dòng rời.
        assertTrue(text.contains("This report summarizes the quarterly performance across all "
                + "regions and highlights key findings for stakeholders."), "2 dòng phải ghép thành 1 đoạn:\n" + text);
        assertTrue(text.contains("The engineering team shipped three major releases during "
                + "the quarter, each with zero critical incidents reported."));
        assertTrue(text.contains("Customer satisfaction scores improved steadily throughout "
                + "the period, reaching an all-time high in the final month."));
    }

    @Test
    void extractPdfText_singlePage_doesNotFilterAnyLine() throws IOException {
        // pageCount<=1: không có "lặp lại trên nhiều trang" nào để so, mọi
        // dòng phải giữ nguyên -- bẫy ceil(1*0.6)=1 sẽ lọc sạch nếu tính sai.
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                cs.beginText();
                cs.setFont(font, 12);
                cs.newLineAtOffset(50, 750);
                cs.showText(HEADER);
                cs.endText();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);

            String text = PdfUploadConnector.extractPdfText(out.toByteArray());
            assertTrue(text.contains(HEADER), "trang đơn không có gì để lọc, dòng phải còn nguyên:\n" + text);
        }
    }
}
