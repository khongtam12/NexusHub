import { Fragment } from "react";

/** Lowercase without accents, one output character per input character (so indexes line up). */
function foldChar(ch: string): string {
  if (ch === "đ" || ch === "Đ") return "d";
  const folded = ch.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase();
  return folded.length === 1 ? folded : ch.toLowerCase();
}

function fold(text: string): string {
  return Array.from(text, foldChar).join("");
}

/**
 * Marks every place `term` occurs in `text`, ignoring case and Vietnamese accents the way the search
 * itself does ("thanh toan" marks "thanh toán"). Each word of the term is marked on its own.
 */
export function Highlight({ text, term }: { text: string; term: string }) {
  const words = fold(term).split(/\s+/).filter((word) => word.length >= 2);
  const chars = Array.from(text);
  if (words.length === 0 || chars.length === 0) return <>{text}</>;

  const folded = chars.map(foldChar).join("");
  // folded has one character per entry of chars only when every foldChar returned one character.
  if (folded.length !== chars.length) return <>{text}</>;

  const marked = new Array<boolean>(chars.length).fill(false);
  for (const word of words) {
    let from = folded.indexOf(word);
    while (from !== -1) {
      marked.fill(true, from, from + word.length);
      from = folded.indexOf(word, from + word.length);
    }
  }

  const parts: { text: string; mark: boolean }[] = [];
  chars.forEach((ch, i) => {
    const last = parts[parts.length - 1];
    if (last && last.mark === marked[i]) last.text += ch;
    else parts.push({ text: ch, mark: marked[i] });
  });

  return (
    <>
      {parts.map((part, i) =>
        part.mark ? (
          <mark key={i} className="rounded-sm bg-amber-100 px-0.5 text-inherit">
            {part.text}
          </mark>
        ) : (
          <Fragment key={i}>{part.text}</Fragment>
        ),
      )}
    </>
  );
}
