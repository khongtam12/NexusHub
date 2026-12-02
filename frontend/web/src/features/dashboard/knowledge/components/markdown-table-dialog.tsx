"use client";

import { useState, type ClipboardEvent } from "react";
import { Button, Input, Modal } from "antd";
import { PlusOutlined, CloseOutlined } from "@ant-design/icons";
import { emptyTable, type MarkdownTable } from "../lib/markdown-table";

const MAX_ROWS = 50;
const MAX_COLUMNS = 12;

function parsePastedGrid(text: string): string[][] | null {
  if (!text.includes("\t") && !text.includes("\n")) return null;
  const lines = text.replace(/\r\n/g, "\n").replace(/\r/g, "\n").split("\n");
  while (lines.length > 0 && lines[lines.length - 1] === "") lines.pop();
  if (lines.length === 0) return null;
  const grid = lines.map((line) => line.split("\t").map((cell) => cell.trim()));
  if (grid.length === 1 && grid[0].length <= 1) return null;
  return grid;
}

export function MarkdownTableDialog({ initial, open, onClose, afterClose, onApply }: {
  initial?: MarkdownTable;
  open: boolean;
  onClose: () => void;
  afterClose: () => void;
  onApply: (table: MarkdownTable) => void;
}) {
  const [table, setTable] = useState(() => initial ?? emptyTable());
  const { header, rows } = table;
  const action = initial ? "Update table" : "Insert table";

  function addRow() {
    setTable((current) => {
      if (current.rows.length >= MAX_ROWS) return current;
      return { ...current, rows: [...current.rows, current.header.map(() => "")] };
    });
  }

  function addColumn() {
    setTable((current) => {
      if (current.header.length >= MAX_COLUMNS) return current;
      return {
        header: [...current.header, ""],
        dividers: [...current.dividers, "---"],
        rows: current.rows.map((row) => [...row, ""]),
      };
    });
  }

  function removeRow(targetIndex: number) {
    setTable((current) => {
      if (current.rows.length <= 1) return current;
      return { ...current, rows: current.rows.filter((_, idx) => idx !== targetIndex) };
    });
  }

  function removeColumn(targetColumn: number) {
    setTable((current) => {
      if (current.header.length <= 1) return current;
      return {
        header: current.header.filter((_, idx) => idx !== targetColumn),
        dividers: current.dividers.filter((_, idx) => idx !== targetColumn),
        rows: current.rows.map((row) => row.filter((_, idx) => idx !== targetColumn)),
      };
    });
  }

  function handleGridPaste(event: ClipboardEvent<HTMLInputElement>, startRow: number, startCol: number) {
    const pasted = parsePastedGrid(event.clipboardData.getData("text/plain"));
    if (!pasted) return;
    event.preventDefault();

    setTable((current) => {
      const maxPastedCols = Math.max(...pasted.map((r) => r.length));
      const targetCols = Math.min(MAX_COLUMNS, Math.max(current.header.length, startCol + maxPastedCols));
      const nextHeader = [...current.header];
      const nextDividers = [...current.dividers];
      while (nextHeader.length < targetCols) {
        nextHeader.push("");
        nextDividers.push("---");
      }

      const dataRowsNeeded =
        startRow === -1
          ? Math.max(current.rows.length, Math.max(1, pasted.length - 1))
          : Math.max(current.rows.length, startRow + pasted.length);
      const targetRows = Math.min(MAX_ROWS, dataRowsNeeded);

      const nextRows = current.rows.map((row) => {
        const copy = [...row];
        while (copy.length < targetCols) copy.push("");
        return copy;
      });
      while (nextRows.length < targetRows) {
        nextRows.push(Array.from({ length: targetCols }, () => ""));
      }

      pasted.forEach((pastedRow, rOffset) => {
        const destRow = startRow + rOffset;
        pastedRow.forEach((value, cOffset) => {
          const destCol = startCol + cOffset;
          if (destCol >= targetCols) return;
          if (destRow === -1) {
            nextHeader[destCol] = value;
          } else if (destRow >= 0 && destRow < targetRows) {
            nextRows[destRow][destCol] = value;
          }
        });
      });

      return { header: nextHeader, dividers: nextDividers, rows: nextRows };
    });
  }

  return (
    <Modal open={open} title={initial ? "Edit table" : "Insert table"} width={760}
      onCancel={onClose} afterClose={afterClose} focusable={{ focusTriggerAfterClose: false }}
      onOk={() => onApply(table)} okText={action} cancelText="Cancel"
      okButtonProps={{ disabled: header.some((label) => !label.trim()) }}>
      <p className="mb-3 text-sm text-slate-400">
        Name each column, enter your data below, or paste directly from Excel / Google Sheets.
      </p>
      <div className="max-h-[50vh] overflow-auto rounded-lg border border-white/10">
        <table className="w-full border-collapse">
          <thead className="bg-orange-500/[0.08]">
            <tr>
              <th scope="col" className="w-20 px-3 text-left text-xs text-orange-300">Header</th>
              {header.map((label, column) => (
                <th key={column} scope="col" className="group min-w-36 border-l border-white/10 p-1.5">
                  <div className="flex items-center gap-1">
                    <Input
                      aria-label={`Column ${column + 1} header`}
                      placeholder={`Column ${column + 1}`}
                      value={label}
                      autoFocus={column === 0}
                      onPaste={(event) => handleGridPaste(event, -1, column)}
                      onChange={(event) => {
                        const value = event.target.value;
                        setTable((current) => ({
                          ...current,
                          header: current.header.map((cell, i) => i === column ? value : cell),
                        }));
                      }}
                    />
                    {header.length > 1 && (
                      <button
                        type="button"
                        onClick={() => removeColumn(column)}
                        title={`Remove column ${column + 1}`}
                        aria-label={`Remove column ${column + 1}`}
                        className="shrink-0 rounded p-1 text-slate-500 opacity-0 transition hover:bg-rose-500/15 hover:text-rose-400 group-hover:opacity-100 focus:opacity-100 cursor-pointer"
                      >
                        <CloseOutlined className="text-[10px]" />
                      </button>
                    )}
                  </div>
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row, index) => (
              <tr key={index} className="group border-t border-white/10">
                <th scope="row" className="w-20 px-3 text-left text-xs font-normal text-slate-400">
                  <div className="flex items-center justify-between gap-1">
                    <span>{index + 1}</span>
                    {rows.length > 1 && (
                      <button
                        type="button"
                        onClick={() => removeRow(index)}
                        title={`Remove row ${index + 1}`}
                        aria-label={`Remove row ${index + 1}`}
                        className="rounded p-1 text-slate-500 opacity-0 transition hover:bg-rose-500/15 hover:text-rose-400 group-hover:opacity-100 focus:opacity-100 cursor-pointer"
                      >
                        <CloseOutlined className="text-[10px]" />
                      </button>
                    )}
                  </div>
                </th>
                {row.map((cell, column) => (
                  <td key={column} className="border-l border-white/10 p-1.5">
                    <Input
                      aria-label={`Row ${index + 1}, column ${column + 1}`}
                      placeholder="Value"
                      value={cell}
                      onPaste={(event) => handleGridPaste(event, index, column)}
                      onChange={(event) => {
                        const value = event.target.value;
                        setTable((current) => ({
                          ...current,
                          rows: current.rows.map((values, i) =>
                            i === index ? values.map((entry, j) => j === column ? value : entry) : values),
                        }));
                      }}
                    />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-1">
          <Button size="small" type="text" icon={<PlusOutlined />} disabled={rows.length >= MAX_ROWS}
            onClick={addRow}>Add row</Button>
          <Button size="small" type="text" icon={<PlusOutlined />} disabled={header.length >= MAX_COLUMNS}
            onClick={addColumn}>Add column</Button>
        </div>
        <span className="text-xs tabular-nums text-slate-400">
          {rows.length} {rows.length === 1 ? "row" : "rows"} · {header.length} {header.length === 1 ? "column" : "columns"}
        </span>
      </div>
    </Modal>
  );
}
