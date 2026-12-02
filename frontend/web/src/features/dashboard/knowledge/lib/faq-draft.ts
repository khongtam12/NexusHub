export type FaqPair = { question: string; answer: string };

const marker = /^(?:[-*]\s+)?(?:(Q|Hỏi)|(A|Đáp|Trả lời))\s*:\s*(.*)$/iu;
const heading = /^\s{0,3}#{1,6}\s/u;
const fence = /^\s*(`{3,}|~{3,})/u;

export function faqPairComplete(pair: FaqPair): boolean {
  return Boolean(pair.question.trim() && pair.answer.trim());
}

export function faqAnswerHasStructure(answer: string): boolean {
  const lines = answer.split(/\r?\n/);
  return lines.some((line) => marker.test(line.trim()) || heading.test(line) || fence.test(line))
    || /^\s*\|.*\|\s*$/u.test(lines[0]);
}

// Accept only explicitly marked pairs. Never discard a preamble or infer a pair from plain text.
export function parseMarkedFaq(text: string): FaqPair[] | null {
  if (!text.trim()) return null;
  const pairs: FaqPair[] = [];
  let pair: FaqPair | null = null;
  let hasAnswer = false;
  for (const line of text.trim().split(/\r?\n/)) {
    const match = marker.exec(line.trim());
    if (match?.[1]) {
      if (pair) {
        if (!hasAnswer || !faqPairComplete(pair) || faqAnswerHasStructure(pair.answer)) return null;
        pairs.push({ question: pair.question.trim(), answer: pair.answer.trim() });
      }
      pair = { question: match[3], answer: "" };
      hasAnswer = false;
    } else if (match?.[2]) {
      if (!pair || hasAnswer) return null;
      pair.answer = match[3];
      hasAnswer = true;
    } else if (pair && hasAnswer) {
      pair.answer += "\n" + line;
    } else if (pair && line.trim()) {
      if (heading.test(line) || fence.test(line)) return null;
      pair.question += " " + line.trim();
    } else if (line.trim()) {
      return null;
    }
  }
  if (!pair || !hasAnswer || !faqPairComplete(pair) || faqAnswerHasStructure(pair.answer)) return null;
  return [...pairs, { question: pair.question.trim(), answer: pair.answer.trim() }];
}

export function hasOpenFaqFence(body: string): boolean {
  let opening = "";
  for (const line of body.split(/\r?\n/)) {
    const match = fence.exec(line);
    if (!match) continue;
    const token = match[1];
    if (!opening) opening = token;
    else if (line.trim().startsWith(opening)) opening = "";
  }
  return Boolean(opening);
}

const viSectionHeading = "## Câu hỏi thường gặp";
const enSectionHeading = "## Frequently asked questions";

export function appendFaqPairs(body: string, pairs: readonly FaqPair[], locale = "vi"): string {
  if (!pairs.length) return body;
  const existing = body.trimEnd();
  const vietnamese = /^vi(?:-|$)/iu.test(locale);
  const sectionHeading = vietnamese ? viSectionHeading : enSectionHeading;
  const [questionLabel, answerLabel] = vietnamese ? ["Hỏi", "Đáp"] : ["Q", "A"];
  const block = pairs.map(({ question, answer }) =>
    `${questionLabel}: ${question.trim().replace(/\s+/gu, " ")}\n${answerLabel}: ${answer.trim()}`).join("\n\n");
  if (!existing) return block;
  const lastHeading = [...existing.matchAll(/^ {0,3}#{1,6}\s+[^\r\n]*$/gmu)].at(-1);
  const tail = lastHeading && [viSectionHeading, enSectionHeading].includes(lastHeading[0].trim())
    ? existing.slice(lastHeading.index + lastHeading[0].length)
    : existing;
  // Isolate new pairs from arbitrary text or incomplete markers already in the article.
  return `${body}${body.endsWith("\n\n") ? "" : body.endsWith("\n") ? "\n" : "\n\n"}${parseMarkedFaq(tail) ? "" : `${sectionHeading}\n\n`}${block}`;
}
