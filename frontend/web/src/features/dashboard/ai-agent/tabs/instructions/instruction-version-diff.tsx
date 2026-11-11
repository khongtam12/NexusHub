"use client";

import { useMemo } from "react";
import { Button, Modal } from "antd";
import { GitCompare } from "lucide-react";

type DiffLine = { type: "same" | "added" | "removed"; text: string };

function lineDiff(before: string, after: string): DiffLine[] {
  const a = before.split("\n");
  const b = after.split("\n");
  const table = Array.from({ length: a.length + 1 }, () => Array<number>(b.length + 1).fill(0));
  for (let i = a.length - 1; i >= 0; i--) for (let j = b.length - 1; j >= 0; j--) table[i][j] = a[i] === b[j] ? table[i + 1][j + 1] + 1 : Math.max(table[i + 1][j], table[i][j + 1]);
  const rows: DiffLine[] = [];
  let i = 0, j = 0;
  while (i < a.length && j < b.length) {
    if (a[i] === b[j]) { rows.push({ type: "same", text: a[i] }); i++; j++; }
    else if (table[i + 1][j] >= table[i][j + 1]) rows.push({ type: "removed", text: a[i++] });
    else rows.push({ type: "added", text: b[j++] });
  }
  while (i < a.length) rows.push({ type: "removed", text: a[i++] });
  while (j < b.length) rows.push({ type: "added", text: b[j++] });
  return rows;
}

interface Props {
  open: boolean;
  fromLabel: string;
  toLabel: string;
  before: string;
  after: string;
  onClose: () => void;
}

export function InstructionVersionDiff({ open, fromLabel, toLabel, before, after, onClose }: Props) {
  const rows = useMemo(() => lineDiff(before, after), [before, after]);
  return (
    <Modal
      open={open}
      onCancel={onClose}
      width={900}
      centered
      title={(
        <div className="flex items-center gap-2.5 text-base font-semibold text-[#F5F6F8]">
          <GitCompare className="h-4 w-4 text-[#DCE6F2]" />
          <div>
            <span>Compare instruction versions</span>
            <p className="mt-1 text-xs font-normal text-[#8B93A1]">{fromLabel} → {toLabel}</p>
          </div>
        </div>
      )}
      footer={(
        <Button onClick={onClose} className="h-9! rounded-lg! border-[#242A35]! bg-transparent! px-4! text-xs text-[#B5BBC5]! hover:border-[#343D4C]! hover:text-[#F5F6F8]!">
          Close
        </Button>
      )}
    >
      <div className="mt-3 max-h-[65vh] overflow-auto rounded-lg border border-[#242A35] bg-[#0B0D12] p-3 font-mono text-xs leading-6">
        {rows.map((row, index) => (
          <div key={`${index}-${row.text}`} className={`whitespace-pre-wrap px-3 ${row.type === "added" ? "bg-emerald-500/10 text-emerald-300" : row.type === "removed" ? "bg-rose-500/10 text-rose-300 line-through" : "text-[#8B93A1]"}`}>
            <span className="mr-3 select-none">{row.type === "added" ? "+" : row.type === "removed" ? "−" : " "}</span>{row.text || " "}
          </div>
        ))}
      </div>
    </Modal>
  );
}
