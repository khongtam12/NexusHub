package iuh.fit.knowledgeservice.service.connector;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class PdfImageExtractor {
    private PdfImageExtractor() {
    }

    private static final int MIN_WIDTH_PX = 100;
    private static final int MIN_HEIGHT_PX = 100;
    private static final int MIN_BYTES = 10 * 1024;
    private static final double REPEATED_PAGE_RATIO = 0.6;

    public record ExtractedImage(int pageNumber, byte[] pngBytes) {
    }

    private record CandidateImage(byte[] pngBytes, String sha256) {
    }

    public static List<ExtractedImage> extract(PDDocument document, int maxImages) throws IOException {
        int pageCount = document.getNumberOfPages();
        List<List<CandidateImage>> perPage = new ArrayList<>(pageCount);
        for (int i = 0; i < pageCount; i++) {
            perPage.add(extractPageImages(document.getPage(i)));
        }

        Set<String> repeatedHashes = findRepeatedHashes(perPage, pageCount);

        List<ExtractedImage> result = new ArrayList<>();
        Set<String> seenHashes = new LinkedHashSet<>();
        for (int i = 0; i < perPage.size() && result.size() < maxImages; i++) {
            for (CandidateImage candidate : perPage.get(i)) {
                if (result.size() >= maxImages) {
                    break;
                }
                if (repeatedHashes.contains(candidate.sha256())) {
                    continue;
                }
                if (!seenHashes.add(candidate.sha256())) {
                    continue;
                }
                result.add(new ExtractedImage(i + 1, candidate.pngBytes()));
            }
        }
        return result;
    }

    private static List<CandidateImage> extractPageImages(PDPage page) throws IOException {
        List<CandidateImage> images = new ArrayList<>();
        PDResources resources = page.getResources();
        if (resources == null) {
            return images;
        }
        for (COSName name : resources.getXObjectNames()) {
            PDXObject xObject = resources.getXObject(name);
            if (!(xObject instanceof PDImageXObject imageXObject)) {
                continue;
            }
            if (imageXObject.getWidth() < MIN_WIDTH_PX || imageXObject.getHeight() < MIN_HEIGHT_PX) {
                continue;
            }
            byte[] pngBytes = toPngBytes(imageXObject);
            if (pngBytes.length < MIN_BYTES) {
                continue;
            }
            images.add(new CandidateImage(pngBytes, sha256Hex(pngBytes)));
        }
        return images;
    }

    private static byte[] toPngBytes(PDImageXObject imageXObject) throws IOException {
        BufferedImage image = imageXObject.getImage();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static Set<String> findRepeatedHashes(List<List<CandidateImage>> perPage, int pageCount) {
        if (pageCount <= 1) {
            return Set.of();
        }
        Map<String, Long> pagesContainingHash = perPage.stream()
                .flatMap(page -> page.stream().map(CandidateImage::sha256).distinct())
                .collect(Collectors.groupingBy(hash -> hash, Collectors.counting()));
        long threshold = Math.max(2, (long) Math.ceil(pageCount * REPEATED_PAGE_RATIO));
        return pagesContainingHash.entrySet().stream()
                .filter(e -> e.getValue() >= threshold)
                .map(Map.Entry::getKey)
                .collect(Collectors.toCollection(HashSet::new));
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }
}
