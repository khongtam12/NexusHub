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

    @Test
    void extractPdfText_keepsTableHeadersAndRowsOnEachPage() throws IOException {
        String[][] rows = {
                {"Orbit plan comparison"},
                {"Plan", "Monthly price (VND)", "Agent seats", "Storage"},
                {"Team | Plus", "679,000", "18", "42 GB"},
                {"Business", "1,079,000", "37", "96 GB"},
                {"Scale", "1,429,000", "61", "160 GB"},
                {"Figures are per workspace."},
        };
        String result = PdfUploadConnector.extractPdfText(buildPositionedPdf(rows, 2));
        String table = "| Plan | Monthly price (VND) | Agent seats | Storage |\n"
                + "| --- | --- | --- | --- |\n"
                + "| Team \\| Plus | 679,000 | 18 | 42 GB |\n"
                + "| Business | 1,079,000 | 37 | 96 GB |\n"
                + "| Scale | 1,429,000 | 61 | 160 GB |";
        assertTrue(result.contains("## PDF page 1\n\n" + table), result);
        assertTrue(result.contains("## PDF page 2\n\n" + table), result);

        String singlePage = PdfUploadConnector.extractPdfText(buildPositionedPdf(rows, 1));
        assertTrue(singlePage.contains("Orbit plan comparison\n\n" + table + "\n\nFigures are per workspace."), singlePage);
    }

    @Test
    void extractPdfText_doesNotTurnParallelProseIntoATable() throws IOException {
        String[][] rows = {
                {"Overview", "Implementation"},
                {"This system uses teams.", "The startup loads settings."},
                {"Workspaces are isolated.", "The scheduler runs later."},
        };
        String result = PdfUploadConnector.extractPdfText(buildPositionedPdf(rows, 1));
        assertFalse(result.contains("| --- |"), result);
        assertTrue(result.contains("This system uses teams. The startup loads settings."), result);
        assertTrue(result.contains("Workspaces are isolated. The scheduler runs later."), result);
    }

    @Test
    void extractPdfText_localSmokeFixtureWhenProvided() throws IOException {
        String fixture = System.getProperty("pdf.table.smoke.fixture");
        org.junit.jupiter.api.Assumptions.assumeTrue(fixture != null);
        String result = PdfUploadConnector.extractPdfText(java.nio.file.Files.readAllBytes(java.nio.file.Path.of(fixture)));
        assertTrue(result.contains("| Business | 1,079,000 | 37 | 96 GB |"), result);
        assertTrue(result.contains("| Scale | 1,429,000 | 61 | 160 GB |"), result);
    }

    private static byte[] buildPositionedPdf(String[][] rows, int pageCount) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            float[] columns = {50, 190, 335, 455};
            for (int p = 0; p < pageCount; p++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                    PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
                    for (int row = 0; row < rows.length; row++) {
                        for (int col = 0; col < rows[row].length; col++) {
                            stream.beginText();
                            stream.setFont(font, 11);
                            stream.newLineAtOffset(columns[col], 750 - row * 25);
                            stream.showText(rows[row][col]);
                            stream.endText();
                        }
                    }
                }
            }
            var out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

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
