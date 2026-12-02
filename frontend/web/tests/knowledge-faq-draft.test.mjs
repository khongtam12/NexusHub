import assert from "node:assert/strict";
import { test } from "node:test";
import {
  appendFaqPairs,
  faqAnswerHasStructure,
  faqPairComplete,
  hasOpenFaqFence,
  parseMarkedFaq,
} from "../src/features/dashboard/knowledge/lib/faq-draft.ts";

const pair = { question: "Đổi hàng trong bao lâu?", answer: "Trong 7 ngày.\n\nGiữ lại hóa đơn." };

test("plain fields serialize to the chunker's explicit Q/A format", () => {
  const text = appendFaqPairs("", [pair, { question: "Ai trả phí?", answer: "Cửa hàng." }]);
  assert.match(text, /^Hỏi: Đổi hàng trong bao lâu\?\nĐáp: Trong 7 ngày\./);
  assert.match(text, /\n\nHỏi: Ai trả phí\?\nĐáp: Cửa hàng\.$/);
  assert.deepEqual(parseMarkedFaq(text)?.[0], pair);
});

test("existing prose or incomplete markers remain intact and isolated", () => {
  const previous = "## Giới thiệu\n\nNội dung cũ.\n\nHỏi: Chưa được trả lời";
  const first = appendFaqPairs(previous, [pair]);
  assert.ok(first.startsWith(`${previous}\n\n## Câu hỏi thường gặp\n\n`));
  assert.equal(appendFaqPairs(first, [pair]).match(/## Câu hỏi thường gặp/g).length, 1);
  assert.equal(appendFaqPairs(previous, []), previous);
});

test("English articles use English labels while both formats stay readable", () => {
  const text = appendFaqPairs("Introduction.", [{ question: "When?", answer: "Tomorrow." }], "en");
  assert.match(text, /## Frequently asked questions\n\nQ: When\?\nA: Tomorrow\./);
  assert.equal(appendFaqPairs(text, [pair], "vi-VN").match(/^## /gm)?.length, 1);
});

test("pasted pairs keep paragraphs and support English and Vietnamese labels", () => {
  assert.deepEqual(parseMarkedFaq("Q: Khi nào?\r\nA: Ngày mai.\r\n\r\nGiờ làm việc.\r\nHỏi: Ở đâu?\r\nTrả lời: Tại cửa hàng."), [
    { question: "Khi nào?", answer: "Ngày mai.\n\nGiờ làm việc." },
    { question: "Ở đâu?", answer: "Tại cửa hàng." },
  ]);
});

test("free text, a preamble, and incomplete Q/A are not imported silently", () => {
  for (const text of ["Văn bản thường", "Giới thiệu\nQ: Khi nào?\nA: Ngày mai.", "Hỏi: Câu 1\nHỏi: Câu 2\nĐáp: Có."]) {
    assert.equal(parseMarkedFaq(text), null);
  }
  assert.equal(faqPairComplete({ question: "Câu hỏi?", answer: "  " }), false);
});

test("do not insert a new pair into an unclosed code fence or accept structural answer lines", () => {
  assert.equal(hasOpenFaqFence("~~~js\nconsole.log(1)"), true);
  assert.equal(hasOpenFaqFence("~~~js\nconsole.log(1)\n~~~~"), false);
  assert.equal(faqAnswerHasStructure("Đoạn một.\n## Một mục khác"), true);
  assert.equal(faqAnswerHasStructure("Đoạn một.\nHỏi: Một câu hỏi khác?"), true);
  assert.equal(faqAnswerHasStructure(pair.answer), false);
});
