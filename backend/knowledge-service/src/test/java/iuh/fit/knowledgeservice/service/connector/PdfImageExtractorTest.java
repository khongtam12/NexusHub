package iuh.fit.knowledgeservice.service.connector;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfImageExtractorTest {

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

    private static void drawImages(PDDocument doc, PDPage page, List<BufferedImage> images) throws IOException {
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            for (BufferedImage image : images) {
                PDImageXObject xObject = LosslessFactory.createFromImage(doc, image);
                cs.drawImage(xObject, 10, 10, image.getWidth(), image.getHeight());
            }
        }
    }

    private static String sha256(BufferedImage image) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(out.toByteArray()));
    }

    @Test
    void repeatedLogoAcrossPages_isRemoved_uniquePerPageImageIsKept() throws Exception {
        BufferedImage logo = randomImage(200, 200, 1);
        BufferedImage unique1 = randomImage(200, 200, 101);
        BufferedImage unique2 = randomImage(200, 200, 102);
        BufferedImage unique3 = randomImage(200, 200, 103);

        try (PDDocument doc = new PDDocument()) {
            PDPage page1 = new PDPage(PDRectangle.A4);
            PDPage page2 = new PDPage(PDRectangle.A4);
            PDPage page3 = new PDPage(PDRectangle.A4);
            doc.addPage(page1);
            doc.addPage(page2);
            doc.addPage(page3);
            drawImages(doc, page1, List.of(logo, unique1));
            drawImages(doc, page2, List.of(logo, unique2));
            drawImages(doc, page3, List.of(logo, unique3));

            List<PdfImageExtractor.ExtractedImage> images = PdfImageExtractor.extract(doc, 100);

            assertEquals(3, images.size(), "logo lặp 3/3 trang phải bị loại, chỉ còn 3 ảnh riêng mỗi trang");
            String logoHash = sha256(logo);
            for (PdfImageExtractor.ExtractedImage image : images) {
                assertTrue(!sha256HexOf(image.pngBytes()).equals(logoHash), "logo không được lọt vào kết quả");
            }
            assertEquals(List.of(1, 2, 3), images.stream().map(PdfImageExtractor.ExtractedImage::pageNumber).toList());
        }
    }

    private static String sha256HexOf(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test
    void twoPages_uniqueImagePerPage_isNotWiped() throws Exception {
        BufferedImage unique = randomImage(200, 200, 55);

        try (PDDocument doc = new PDDocument()) {
            PDPage page1 = new PDPage(PDRectangle.A4);
            PDPage page2 = new PDPage(PDRectangle.A4);
            doc.addPage(page1);
            doc.addPage(page2);
            drawImages(doc, page1, List.of(unique));

            List<PdfImageExtractor.ExtractedImage> images = PdfImageExtractor.extract(doc, 100);

            assertEquals(1, images.size(), "PDF 2 trang không có ảnh nào lặp thật thì không được xoá ảnh hợp lệ");
        }
    }

    @Test
    void tooSmallImage_isRejected() throws Exception {
        BufferedImage tiny = randomImage(50, 50, 7);

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            drawImages(doc, page, List.of(tiny));

            List<PdfImageExtractor.ExtractedImage> images = PdfImageExtractor.extract(doc, 100);

            assertEquals(0, images.size(), "ảnh 50x50 phải bị loại vì dưới ngưỡng 100x100");
        }
    }

    @Test
    void moreThan100Images_capsAt100() throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            for (int i = 0; i < 120; i++) {
                drawImages(doc, page, List.of(randomImage(100, 100, 1000 + i)));
            }

            List<PdfImageExtractor.ExtractedImage> images = PdfImageExtractor.extract(doc, 100);

            assertEquals(100, images.size(), "120 ảnh hợp lệ phải dừng ở trần 100");
        }
    }

    @Test
    void identicalImageTwiceInSameFile_mirroredOnlyOnce() throws Exception {
        BufferedImage icon = randomImage(150, 150, 42);

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            drawImages(doc, page, List.of(icon, icon));

            List<PdfImageExtractor.ExtractedImage> images = PdfImageExtractor.extract(doc, 100);

            assertEquals(1, images.size(),
                    "ảnh giống hệt xuất hiện 2 lần trong cùng file chỉ được giữ 1 lần");
        }
    }
}
