"use client";

import { useState } from "react";
import { Button, Input, Modal } from "antd";
import { DeleteOutlined, PlusOutlined } from "@ant-design/icons";
import {
  faqAnswerHasStructure,
  faqPairComplete,
  parseMarkedFaq,
  type FaqPair,
} from "../lib/faq-draft";

const emptyPair = (): FaqPair => ({ question: "", answer: "" });

export function FaqDraftDialog({ onClose, onInsert }: {
  onClose: () => void;
  onInsert: (pairs: FaqPair[]) => void;
}) {
  const [rows, setRows] = useState(() => [{ id: 0, ...emptyPair() }]);
  const [nextId, setNextId] = useState(1);
  const [paste, setPaste] = useState("");
  const [pasteError, setPasteError] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const update = (id: number, field: keyof FaqPair, value: string) =>
    setRows((current) => current.map((row) => row.id === id ? { ...row, [field]: value } : row));

  const insert = () => {
    setSubmitted(true);
    if (rows.some((row) => !faqPairComplete(row) || faqAnswerHasStructure(row.answer))) return;
    onInsert(rows.map(({ question, answer }) => ({ question, answer })));
  };

  const importPairs = () => {
    const pairs = parseMarkedFaq(paste);
    if (!pairs) {
      setPasteError(true);
      return;
    }
    setRows((current) => [
      ...current.filter((row) => row.question.trim() || row.answer.trim()),
      ...pairs.map((pair, i) => ({ ...pair, id: nextId + i })),
    ]);
    setNextId(nextId + pairs.length);
    setPaste("");
    setPasteError(false);
  };

  return (
    <Modal open title="Write FAQ pairs" width={640} onCancel={onClose} onOk={insert}
      okText="Insert at end" cancelText="Cancel">
      <p className="mb-4 text-sm text-slate-400">
        Enter each question and answer separately. The pairs are added at the end without replacing existing content.
      </p>
      <div className="max-h-[50vh] space-y-4 overflow-y-auto pr-2">
        {rows.map((row, index) => {
          const hasStructure = faqAnswerHasStructure(row.answer);
          const incomplete = submitted && !faqPairComplete(row);
          return (
            <fieldset key={row.id} className="relative min-w-0 space-y-2 border-b border-white/10 pb-4">
              <legend className="mb-1 text-sm font-semibold">Pair {index + 1}</legend>
              {rows.length > 1 && (
                <Button type="text" size="small" className="!absolute right-0 -top-3" icon={<DeleteOutlined />}
                  aria-label={`Remove pair ${index + 1}`}
                  onClick={() => setRows((current) => current.filter((item) => item.id !== row.id))} />
              )}
              <label className="block" htmlFor={`faq-question-${row.id}`}>Question</label>
              <Input id={`faq-question-${row.id}`} value={row.question}
                status={incomplete && !row.question.trim() ? "error" : undefined}
                placeholder="Example: How long do I have to exchange an item?"
                onChange={(event) => update(row.id, "question", event.target.value)} />
              <label className="block" htmlFor={`faq-answer-${row.id}`}>Answer</label>
              <Input.TextArea id={`faq-answer-${row.id}`} value={row.answer} rows={3}
                status={hasStructure || (incomplete && !row.answer.trim()) ? "error" : undefined}
                placeholder="Example: Within seven days of delivery."
                onChange={(event) => update(row.id, "answer", event.target.value)} />
              {hasStructure && <p role="alert" className="text-sm text-amber-300">
                Add separate questions as new pairs. Use the article editor for headings or code blocks.
              </p>}
              {incomplete && <p role="alert" className="text-sm text-amber-300">Enter both a question and an answer.</p>}
            </fieldset>
          );
        })}
      </div>
      <Button className="mt-3" icon={<PlusOutlined />} onClick={() => {
        setRows((current) => [...current, { ...emptyPair(), id: nextId }]);
        setNextId(nextId + 1);
      }}>Add question</Button>
      <details className="mt-4 border-t border-white/10 pt-3 text-sm">
        <summary className="cursor-pointer font-medium focus-visible:outline-2">Paste existing FAQs</summary>
        <label className="mb-2 mt-3 block text-slate-400" htmlFor="faq-paste">
          Start question and answer lines with Q: and A:. Vietnamese labels are also accepted.
        </label>
        <Input.TextArea id="faq-paste" rows={3} value={paste}
          onChange={(event) => { setPaste(event.target.value); setPasteError(false); }} />
        {pasteError && <p role="alert" className="mt-2 text-amber-300">
          No complete pairs could be read. Your article is unchanged. Enter the pairs separately or use the article editor.
        </p>}
        <Button className="mt-2" disabled={!paste.trim()} onClick={importPairs}>Review pasted pairs</Button>
      </details>
    </Modal>
  );
}
