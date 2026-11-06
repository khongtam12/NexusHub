/**
 * Nhận diện lệnh "/từ-khoá" trong ô soạn tin và tìm macro phù hợp.
 * Dùng chung cho textarea (chat) và tiptap (email). Không import gì để kiểm tra độc lập được.
 */

const MAX_QUERY_LENGTH = 40;

/**
 * "/" phải đứng đầu dòng hoặc sau khoảng trắng (nên "http://" hay "a/b" không kích hoạt).
 * Ký tự ngay sau "/" không được là khoảng trắng, nên "a / b" cũng không kích hoạt.
 * Từ khoá được chứa khoảng trắng vì tên macro thường có nhiều từ.
 */
const SLASH_PATTERN = new RegExp(String.raw`(?:^|\s)\/((?:[^\s/][^\n/]{0,${MAX_QUERY_LENGTH - 1}})?)$`);

export interface SlashMatch {
  /** Vị trí của ký tự "/" trong đoạn text trước con trỏ. */
  start: number;
  query: string;
}

/** Tìm lệnh slash ngay trước con trỏ. */
export function findSlashQuery(textBeforeCursor: string): SlashMatch | null {
  const match = SLASH_PATTERN.exec(textBeforeCursor);
  if (!match) return null;
  const query = match[1];
  return { start: textBeforeCursor.length - query.length - 1, query };
}

export interface SearchableMacro {
  name: string;
  usageCount?: number;
}

/**
 * Lọc và xếp hạng macro theo từ khoá:
 * tên bắt đầu bằng từ khoá > có một từ bắt đầu bằng từ khoá > chứa từ khoá;
 * cùng hạng thì macro dùng nhiều hơn đứng trước, rồi theo tên.
 * Không phân biệt hoa thường và dấu tiếng Việt.
 */
export function filterMacros<T extends SearchableMacro>(macros: T[], query: string, limit = 8): T[] {
  const q = normalize(query.trim());
  const ranked: Array<{ macro: T; rank: number }> = [];
  for (const macro of macros) {
    const name = normalize(macro.name);
    let rank: number;
    if (!q) rank = 0;
    else if (name.startsWith(q)) rank = 0;
    else if (name.split(/\s+/).some((word) => word.startsWith(q))) rank = 1;
    else if (name.includes(q)) rank = 2;
    else continue;
    ranked.push({ macro, rank });
  }
  ranked.sort(
    (a, b) =>
      a.rank - b.rank ||
      (b.macro.usageCount ?? 0) - (a.macro.usageCount ?? 0) ||
      a.macro.name.localeCompare(b.macro.name, "vi"),
  );
  return ranked.slice(0, limit).map((entry) => entry.macro);
}

/** Bỏ dấu và chuyển chữ thường để "hoan tien" tìm ra "Hoàn tiền". */
export function normalize(value: string): string {
  return value
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .replace(/đ/g, "d")
    .replace(/Đ/g, "D")
    .toLowerCase();
}
