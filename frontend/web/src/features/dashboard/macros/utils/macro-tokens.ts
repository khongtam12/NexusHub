/**
 * Chuyển đổi giữa nội dung macro dạng plain text (token {{key|fallback}}) và các phần tử
 * hiển thị trong editor / composer. Không import gì để dùng được ở mọi nơi.
 *
 * Quy tắc token phải khớp với MacroVariableService ở conversation-service.
 */

export const MAX_FALLBACK_LENGTH = 100;

const TOKEN_SOURCE = String.raw`\{\{\s*([a-z_]+)\s*(?:\|([^|{}\r\n]{0,${MAX_FALLBACK_LENGTH}}))?\}\}`;

export type MacroSegment =
  | { type: "text"; text: string }
  | { type: "variable"; key: string; fallback: string };

/** Tạo token từ key và giá trị dự phòng (đã được làm sạch). */
export function toToken(key: string, fallback?: string | null): string {
  const clean = sanitizeFallback(fallback ?? "");
  return clean ? `{{${key}|${clean}}}` : `{{${key}}}`;
}

/** Bỏ các ký tự không được phép trong fallback (| { } và xuống dòng), cắt theo giới hạn. */
export function sanitizeFallback(value: string): string {
  return value.replace(/[|{}\r\n]/g, "").slice(0, MAX_FALLBACK_LENGTH);
}

/** Tách một dòng text thành các đoạn text và biến. */
export function parseLine(line: string): MacroSegment[] {
  const segments: MacroSegment[] = [];
  const pattern = new RegExp(TOKEN_SOURCE, "g");
  let cursor = 0;
  let match: RegExpExecArray | null;
  while ((match = pattern.exec(line)) !== null) {
    if (match.index > cursor) {
      segments.push({ type: "text", text: line.slice(cursor, match.index) });
    }
    segments.push({ type: "variable", key: match[1], fallback: match[2] ?? "" });
    cursor = match.index + match[0].length;
  }
  if (cursor < line.length) {
    segments.push({ type: "text", text: line.slice(cursor) });
  }
  return segments;
}

/** Tách nội dung thành từng dòng, mỗi dòng là danh sách đoạn. */
export function parseBody(body: string | null | undefined): MacroSegment[][] {
  if (!body) return [];
  return body.replace(/\r\n?/g, "\n").split("\n").map(parseLine);
}

// ---------------------------------------------------------------- tiptap JSON

/** Kiểu tối thiểu của JSON tiptap mà editor macro dùng. */
export interface MacroDocNode {
  type: string;
  text?: string;
  attrs?: Record<string, unknown>;
  content?: MacroDocNode[];
}

export const VARIABLE_NODE = "macroVariable";

/** Nội dung macro sang document tiptap: mỗi dòng một paragraph, token thành node biến. */
export function bodyToDoc(body: string | null | undefined): MacroDocNode {
  const lines = parseBody(body);
  const paragraphs: MacroDocNode[] = (lines.length ? lines : [[]]).map((segments) => {
    const content: MacroDocNode[] = segments.map((segment) =>
      segment.type === "text"
        ? { type: "text", text: segment.text }
        : { type: VARIABLE_NODE, attrs: { key: segment.key, fallback: segment.fallback } },
    );
    return content.length ? { type: "paragraph", content } : { type: "paragraph" };
  });
  return { type: "doc", content: paragraphs };
}

/** Document tiptap sang nội dung macro. Bỏ khoảng trắng thừa ở đầu và cuối. */
export function docToBody(doc: MacroDocNode | null | undefined): string {
  const blocks = doc?.content ?? [];
  const lines = blocks.map((block) => inlineToText(block.content ?? []));
  return lines.join("\n").replace(/^\s+|\s+$/g, "");
}

function inlineToText(nodes: MacroDocNode[]): string {
  return nodes
    .map((node) => {
      if (node.type === "text") return node.text ?? "";
      if (node.type === "hardBreak") return "\n";
      if (node.type === VARIABLE_NODE) {
        const key = String(node.attrs?.key ?? "");
        return key ? toToken(key, String(node.attrs?.fallback ?? "")) : "";
      }
      return inlineToText(node.content ?? []);
    })
    .join("");
}

// ---------------------------------------------------------------- render

/**
 * Thay biến bằng giá trị thật. Biến không có giá trị thì dùng fallback, không có fallback thì để trống.
 * Kết quả là plain text (chưa escape HTML).
 */
export function renderBody(
  body: string | null | undefined,
  values: Partial<Record<string, string | null | undefined>>,
): string {
  return parseBody(body)
    .map((segments) =>
      segments
        .map((segment) => {
          if (segment.type === "text") return segment.text;
          const value = values[segment.key]?.trim();
          return value || segment.fallback;
        })
        .join(""),
    )
    .join("\n");
}

/** Bản xem trước ngắn gọn cho danh sách: biến hiển thị dạng [label]. */
export function previewBody(body: string | null | undefined, labels: Record<string, string> = {}): string {
  return parseBody(body)
    .map((segments) =>
      segments
        .map((segment) => (segment.type === "text" ? segment.text : `[${labels[segment.key] ?? segment.key}]`))
        .join(""),
    )
    .join(" ")
    .trim();
}
