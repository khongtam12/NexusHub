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

class PdfUploadConnectorTest {

    private static final String HEADER = "ACME Corp - Internal Document";
    private static final String FOOTER = "Confidential - do not distribute";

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

        assertTrue(text.contains("This report summarizes the quarterly performance across all "
                + "regions and highlights key findings for stakeholders."), "2 dòng phải ghép thành 1 đoạn:\n" + text);
        assertTrue(text.contains("The engineering team shipped three major releases during "
                + "the quarter, each with zero critical incidents reported."));
        assertTrue(text.contains("Customer satisfaction scores improved steadily throughout "
                + "the period, reaching an all-time high in the final month."));
    }

    @Test
    void extractPdfText_twoPages_doesNotWipeContentWithoutRealRepetition() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            String[] pageOneLines = {"Content unique to page one, does not repeat anywhere else."};
            String[] pageTwoLines = {"Content unique to page two, also does not repeat."};
            String[][] pages = {pageOneLines, pageTwoLines};
            for (String[] lines : pages) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                    cs.beginText();
                    cs.setFont(font, 12);
                    cs.newLineAtOffset(50, 750);
                    cs.showText(lines[0]);
                    cs.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);

            String text = PdfUploadConnector.extractPdfText(out.toByteArray());
            assertTrue(text.contains(pageOneLines[0]), "PDF 2 trang không có gì lặp thật thì không được xoá nội dung:\n" + text);
            assertTrue(text.contains(pageTwoLines[0]), "PDF 2 trang không có gì lặp thật thì không được xoá nội dung:\n" + text);
        }
    }

    @Test
    void extractPdfText_singlePage_doesNotFilterAnyLine() throws IOException {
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
