package iuh.fit.knowledgeservice.service.connector;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Recognizes regular tables in the text layer; ambiguous layouts stay plain text. */
final class PdfTableText extends PDFTextStripper {
    private static final float MIN_COLUMN_GAP = 12;
    private static final float ALIGNMENT_TOLERANCE = 5;
    private static final int MAX_COLUMNS = 16;
    private static final int MAX_WORDS_PER_LINE = 256;
    private static final Pattern NUMBER = Pattern.compile(
            "^[+−-]?[\\p{Sc}]?\\s*\\p{Nd}[\\p{Nd}.,]*(?:\\s*[%\\p{Sc}\\p{L}]{1,5})?$");

    record Block(String text, boolean table) {}
    private record Word(String text, float left, float right, float y, float size) {}
    private record Line(String text, float y, List<Word> cells) {}

    private final List<Line> lines = new ArrayList<>();
    private final List<Word> words = new ArrayList<>();
    private boolean unsupportedLine;

    PdfTableText() {
        setSortByPosition(true);
    }

    List<Block> readPage(PDDocument document, int page) throws IOException {
        lines.clear();
        setStartPage(page);
        setEndPage(page);
        List<String> raw = getText(document).lines().map(String::strip).filter(line -> !line.isBlank()).toList();
        if (!raw.equals(lines.stream().map(Line::text).toList())) {
            return raw.stream().map(line -> new Block(line, false)).toList();
        }
        return toBlocks();
    }

    @Override
    protected void writeString(String text, List<TextPosition> positions) throws IOException {
        super.writeString(text, positions);
        if (words.size() >= MAX_WORDS_PER_LINE || positions.isEmpty() || text.indexOf('\n') >= 0) {
            unsupportedLine = true;
        }
        if (unsupportedLine || text.isBlank()) return;

        float left = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        float y = positions.get(0).getYDirAdj();
        float size = positions.get(0).getFontSizeInPt();
        for (TextPosition position : positions) {
            if (position.getUnicode().isBlank()) continue;
            if (position.getDir() != 0 || Math.abs(y - position.getYDirAdj()) > 2) {
                unsupportedLine = true;
            }
            left = Math.min(left, position.getXDirAdj());
            right = Math.max(right, position.getXDirAdj() + position.getWidthDirAdj());
        }
        words.add(new Word(text, left, right, y, size));
    }

    @Override
    protected void writeLineSeparator() throws IOException {
        finishLine();
        super.writeLineSeparator();
    }

    @Override
    protected void endArticle() throws IOException {
        finishLine();
        super.endArticle();
    }

    private void finishLine() {
        if (!words.isEmpty()) {
            var cells = new ArrayList<Word>();
            Word first = words.get(0);
            float right = first.right();
            StringBuilder value = new StringBuilder(first.text());
            for (int i = 1; i < words.size(); i++) {
                Word word = words.get(i);
                if (word.left() < first.left() || Math.abs(word.y() - first.y()) > 2) unsupportedLine = true;
                if (word.left() - right >= Math.max(MIN_COLUMN_GAP, first.size() * 1.25f)) {
                    cells.add(new Word(value.toString(), first.left(), right, first.y(), first.size()));
                    first = word;
                    right = word.right();
                    value = new StringBuilder(word.text());
                } else {
                    value.append(getWordSeparator()).append(word.text());
                    right = Math.max(right, word.right());
                }
            }
            cells.add(new Word(value.toString(), first.left(), right, first.y(), first.size()));
            String text = words.stream().map(Word::text).collect(Collectors.joining(getWordSeparator())).strip();
            lines.add(new Line(text, words.get(0).y(), unsupportedLine ? List.of() : cells));
        }
        words.clear();
        unsupportedLine = false;
    }

    private List<Block> toBlocks() {
        List<Block> blocks = new ArrayList<>();
        for (int index = 0; index < lines.size();) {
            int end = tableEnd(index);
            if (end == index) {
                blocks.add(new Block(lines.get(index++).text(), false));
                continue;
            }
            Line header = lines.get(index);
            List<String> markdown = new ArrayList<>();
            markdown.add(markdownRow(header));
            markdown.add("| " + String.join(" | ", Collections.nCopies(header.cells().size(), "---")) + " |");
            lines.subList(index + 1, end).stream().map(PdfTableText::markdownRow).forEach(markdown::add);
            blocks.add(new Block(String.join("\n", markdown), true));
            index = end;
        }
        return blocks;
    }

    private int tableEnd(int start) {
        // Require a label row plus at least two aligned data rows, with a
        // consistently numeric column. Prose in parallel columns alone isn't evidence.
        if (start + 2 >= lines.size()) return start;
        Line header = lines.get(start);
        int columns = header.cells().size();
        if (columns < 2 || columns > MAX_COLUMNS || !header.cells().stream()
                .allMatch(cell -> cell.text().codePoints().anyMatch(Character::isLetter) && !numeric(cell))) return start;

        Line first = lines.get(start + 1);
        float pitch = lines.get(start + 2).y() - first.y();
        if (pitch < 5 || pitch > 72 || !regularGap(header, first, pitch)
                || !aligned(header, first, ALIGNMENT_TOLERANCE)) return start;
        int numericColumns = numericColumns(first);
        int end = start + 2;
        for (; end < lines.size(); end++) {
            Line next = lines.get(end);
            if (!regularGap(lines.get(end - 1), next, pitch) || !aligned(first, next, ALIGNMENT_TOLERANCE)
                    || !aligned(header, next, ALIGNMENT_TOLERANCE)) break;
            int sharedNumeric = numericColumns & numericColumns(next);
            if (sharedNumeric == 0) break;
            numericColumns = sharedNumeric;
        }
        return numericColumns != 0 && end >= start + 3 ? end : start;
    }

    private static boolean regularGap(Line before, Line after, float pitch) {
        return Math.abs(after.y() - before.y() - pitch) <= Math.max(2, pitch * .30f);
    }

    private static boolean aligned(Line reference, Line next, float tolerance) {
        if (reference.cells().size() != next.cells().size()) return false;
        for (int i = 0; i < reference.cells().size(); i++) {
            Word a = reference.cells().get(i);
            Word b = next.cells().get(i);
            if (Math.min(Math.abs(a.left() - b.left()), Math.abs(a.right() - b.right())) > tolerance) return false;
        }
        return true;
    }

    private static int numericColumns(Line line) {
        int mask = 0;
        for (int i = 0; i < line.cells().size(); i++) {
            if (numeric(line.cells().get(i))) mask |= 1 << i;
        }
        return mask;
    }

    private static boolean numeric(Word cell) {
        return NUMBER.matcher(cell.text().strip()).matches();
    }

    private static String markdownRow(Line line) {
        return "| " + line.cells().stream().map(Word::text).map(String::strip)
                .map(cell -> cell.replace("\\", "&#92;").replace("|", "\\|"))
                .collect(Collectors.joining(" | ")) + " |";
    }
}
