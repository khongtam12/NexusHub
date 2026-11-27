"use client";

import { useMemo, useRef, useState } from "react";
import {
  BulkInvitationItemPayload,
  BulkInvitationResponse,
  membershipService,
} from "@/services/membership.service";
import { toast } from "@/components/ui/toast";
import { getActionErrorFeedback } from "@/lib/action-error";

interface ImportTeammatesCsvModalProps {
  isOpen: boolean;
  tenantId: string;
  onClose: () => void;
  onSuccess: () => void;
}

interface ParsedCsvRow {
  rowNum: number;
  email: string;
  name: string;
  role: "ADMIN" | "AGENT";
  seatType: "FULL_SEAT" | "LITE_SEAT";
  error?: string;
}

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function parseCsvRows(
  rawText: string,
  defaultRole: "ADMIN" | "AGENT",
  defaultSeat: "FULL_SEAT" | "LITE_SEAT",
): ParsedCsvRow[] {
  const lines = rawText
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter(Boolean);
  if (lines.length === 0) return [];

  const firstLower = lines[0].toLowerCase();
  const hasHeader =
    firstLower.includes("email") ||
    firstLower.includes("role") ||
    firstLower.includes("seat");
  const dataLines = hasHeader ? lines.slice(1) : lines;

  const seen = new Set<string>();
  return dataLines.map((line, index) => {
    const parts = line
      .split(",")
      .map((cell) => cell.trim().replace(/^"|"$/g, ""));
    const email = (parts[0] || "").trim();
    const name = (parts[1] || "").trim();
    const rawRole = (parts[2] || "").trim().toUpperCase();
    const rawSeat = (parts[3] || "").trim().toUpperCase();

    let role: "ADMIN" | "AGENT" = defaultRole;
    let error: string | undefined;

    if (!email || !EMAIL_RE.test(email)) {
      error = "Invalid email format";
    } else if (seen.has(email.toLowerCase())) {
      error = "Duplicate email in file";
    } else {
      seen.add(email.toLowerCase());
    }

    if (!error && rawRole) {
      if (rawRole === "ADMIN") role = "ADMIN";
      else if (rawRole === "AGENT") role = "AGENT";
      else if (rawRole === "OWNER") error = "Owner role cannot be assigned via CSV";
      else error = `Unsupported role "${parts[2]}" (use ADMIN or AGENT)`;
    }

    let seatType: "FULL_SEAT" | "LITE_SEAT" = defaultSeat;
    if (!error && rawSeat) {
      if (rawSeat === "FULL" || rawSeat === "FULL_SEAT") seatType = "FULL_SEAT";
      else if (rawSeat === "LITE" || rawSeat === "LITE_SEAT") seatType = "LITE_SEAT";
      else error = `Unsupported seat "${parts[3]}" (use FULL_SEAT or LITE_SEAT)`;
    }

    return {
      rowNum: index + 1,
      email,
      name,
      role,
      seatType,
      error,
    };
  });
}

export function ImportTeammatesCsvModal({
  isOpen,
  tenantId,
  onClose,
  onSuccess,
}: ImportTeammatesCsvModalProps) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [rawCsv, setRawCsv] = useState("");
  const [fileName, setFileName] = useState<string | null>(null);
  const [defaultRole, setDefaultRole] = useState<"ADMIN" | "AGENT">("AGENT");
  const [defaultSeat, setDefaultSeat] = useState<"FULL_SEAT" | "LITE_SEAT">(
    "FULL_SEAT",
  );
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState<BulkInvitationResponse | null>(null);

  const parsedRows = useMemo(
    () => parseCsvRows(rawCsv, defaultRole, defaultSeat),
    [rawCsv, defaultRole, defaultSeat],
  );
  const validRows = useMemo(
    () => parsedRows.filter((r) => !r.error),
    [parsedRows],
  );

  if (!isOpen) return null;

  const handleDownloadTemplate = () => {
    const csv = [
      "email,name,role,seatType",
      "alice@company.com,Alice Nguyen,AGENT,FULL_SEAT",
      "bob@company.com,Bob Tran,ADMIN,FULL_SEAT",
      "carol@company.com,Carol Le,AGENT,LITE_SEAT",
    ].join("\n");
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "teammates_invite_template.csv";
    a.click();
    URL.revokeObjectURL(url);
  };

  const handleFileChange = (file?: File | null) => {
    if (!file) return;
    setFileName(file.name);
    setResult(null);
    const reader = new FileReader();
    reader.onload = () => {
      setRawCsv(typeof reader.result === "string" ? reader.result : "");
    };
    reader.readAsText(file);
  };

  const handleResetAndClose = () => {
    setRawCsv("");
    setFileName(null);
    setResult(null);
    if (fileInputRef.current) fileInputRef.current.value = "";
    onClose();
  };

  const handleSubmit = async () => {
    if (!tenantId || validRows.length === 0) return;
    setSubmitting(true);
    try {
      const items: BulkInvitationItemPayload[] = validRows.map((r) => ({
        email: r.email,
        name: r.name || undefined,
        role: r.role,
        seatType: r.seatType,
      }));
      const resp = await membershipService.bulkInviteTeammates(tenantId, items);
      const hasIssues =
        resp.skippedDuplicates.length > 0 || resp.errors.length > 0;

      if (resp.sentCount > 0) {
        toast.success(`Sent ${resp.sentCount} teammate invitation(s).`);
        onSuccess();
      } else {
        toast.info("No new invitations were sent.");
      }

      if (!hasIssues && resp.sentCount > 0) {
        handleResetAndClose();
      } else {
        setResult(resp);
      }
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to import teammates");
      toast.error(fb.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
      onClick={handleResetAndClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="flex max-h-[88vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-white/10 bg-[#10121a] text-slate-200 shadow-2xl"
      >
        {/* Header */}
        <div className="flex items-start justify-between border-b border-white/10 px-6 py-4">
          <div>
            <h2 className="text-base font-bold text-white">
              Import teammates from CSV
            </h2>
            <p className="mt-0.5 text-xs text-slate-400">
              Upload a CSV file to invite multiple teammates at once.
            </p>
          </div>
          <button
            type="button"
            onClick={handleResetAndClose}
            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-white/10 hover:text-white"
          >
            ✕
          </button>
        </div>

        {/* Body */}
        <div className="flex-1 space-y-4 overflow-y-auto px-6 py-5">
          {result ? (
            <div className="space-y-4">
              <div className="grid grid-cols-3 gap-3">
                <div className="rounded-xl border border-emerald-500/25 bg-emerald-500/10 p-3.5">
                  <div className="text-[11px] font-medium text-emerald-300">
                    Invitations sent
                  </div>
                  <div className="mt-1 text-2xl font-bold text-white">
                    {result.sentCount}
                  </div>
                </div>
                <div className="rounded-xl border border-amber-500/25 bg-amber-500/10 p-3.5">
                  <div className="text-[11px] font-medium text-amber-300">
                    Skipped duplicates
                  </div>
                  <div className="mt-1 text-2xl font-bold text-white">
                    {result.skippedDuplicates.length}
                  </div>
                </div>
                <div className="rounded-xl border border-rose-500/25 bg-rose-500/10 p-3.5">
                  <div className="text-[11px] font-medium text-rose-300">
                    Errors
                  </div>
                  <div className="mt-1 text-2xl font-bold text-white">
                    {result.errors.length}
                  </div>
                </div>
              </div>

              {result.skippedDuplicates.length > 0 && (
                <div className="rounded-xl border border-amber-500/20 bg-amber-500/5 p-3 text-xs text-amber-200">
                  <strong>Already active or invited:</strong>{" "}
                  {result.skippedDuplicates.join(", ")}
                </div>
              )}

              {result.errors.length > 0 && (
                <div className="space-y-1 rounded-xl border border-rose-500/20 bg-rose-500/5 p-3 text-xs text-rose-200">
                  <strong>Failed rows:</strong>
                  {result.errors.map((e, i) => (
                    <div key={`${e.row}-${i}`}>
                      Row {e.row} ({e.email || "empty"}): {e.reason}
                    </div>
                  ))}
                </div>
              )}
            </div>
          ) : (
            <>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-3 text-xs">
                  <label className="flex items-center gap-1.5 text-slate-400">
                    <span>Default role:</span>
                    <select
                      value={defaultRole}
                      onChange={(e) =>
                        setDefaultRole(e.target.value as "ADMIN" | "AGENT")
                      }
                      className="rounded-lg border border-white/10 bg-[#161925] px-2 py-1 text-xs text-white outline-none"
                    >
                      <option value="AGENT">Agent</option>
                      <option value="ADMIN">Admin</option>
                    </select>
                  </label>
                  <label className="flex items-center gap-1.5 text-slate-400">
                    <span>Default seat:</span>
                    <select
                      value={defaultSeat}
                      onChange={(e) =>
                        setDefaultSeat(
                          e.target.value as "FULL_SEAT" | "LITE_SEAT",
                        )
                      }
                      className="rounded-lg border border-white/10 bg-[#161925] px-2 py-1 text-xs text-white outline-none"
                    >
                      <option value="FULL_SEAT">Full seat</option>
                      <option value="LITE_SEAT">Lite seat</option>
                    </select>
                  </label>
                </div>

                <button
                  type="button"
                  onClick={handleDownloadTemplate}
                  className="rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-xs font-medium text-slate-200 transition hover:bg-white/10"
                >
                  Download template.csv
                </button>
              </div>

              {/* Dropzone */}
              <div
                onDragOver={(e) => e.preventDefault()}
                onDrop={(e) => {
                  e.preventDefault();
                  handleFileChange(e.dataTransfer.files?.[0]);
                }}
                onClick={() => fileInputRef.current?.click()}
                className="flex cursor-pointer flex-col items-center justify-center rounded-xl border border-dashed border-white/15 bg-white/[0.02] px-4 py-5 text-center transition hover:border-orange-500/40 hover:bg-white/[0.04]"
              >
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".csv,text/csv"
                  className="hidden"
                  onChange={(e) => handleFileChange(e.target.files?.[0])}
                />
                <div className="text-xs font-semibold text-white">
                  {fileName
                    ? `Selected file: ${fileName}`
                    : "Click to upload or drag & drop a .csv file"}
                </div>
                <div className="mt-1 text-[11px] text-slate-400">
                  Columns: <code>email, name, role, seatType</code>
                </div>
                {fileName && (
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      setRawCsv("");
                      setFileName(null);
                      if (fileInputRef.current) fileInputRef.current.value = "";
                    }}
                    className="mt-2 rounded-lg border border-white/10 bg-white/5 px-2.5 py-1 text-[11px] font-medium text-slate-300 transition hover:bg-white/10 hover:text-white"
                  >
                    Remove file
                  </button>
                )}
              </div>

              {/* Preview Table */}
              {parsedRows.length > 0 && (
                <div className="space-y-2">
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-semibold text-white">
                      Preview ({validRows.length} valid / {parsedRows.length} total)
                    </span>
                    {parsedRows.length > validRows.length && (
                      <span className="text-amber-300">
                        {parsedRows.length - validRows.length} row(s) have errors and will be skipped
                      </span>
                    )}
                  </div>
                  <div className="max-h-48 overflow-auto rounded-xl border border-white/10">
                    <table className="w-full text-left text-xs">
                      <thead className="sticky top-0 bg-[#151824] text-[10px] uppercase tracking-wider text-slate-400">
                        <tr>
                          <th className="px-3 py-2">#</th>
                          <th className="px-3 py-2">Email</th>
                          <th className="px-3 py-2">Role</th>
                          <th className="px-3 py-2">Seat</th>
                          <th className="px-3 py-2">Status</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-white/5">
                        {parsedRows.map((row) => (
                          <tr key={row.rowNum} className="bg-[#0f1119]">
                            <td className="px-3 py-2 text-slate-500">
                              {row.rowNum}
                            </td>
                            <td className="px-3 py-2 text-white">
                              {row.email || "—"}
                            </td>
                            <td className="px-3 py-2 text-slate-300">
                              {row.role}
                            </td>
                            <td className="px-3 py-2 text-slate-300">
                              {row.seatType === "FULL_SEAT" ? "FULL" : "LITE"}
                            </td>
                            <td className="px-3 py-2">
                              {row.error ? (
                                <span className="text-rose-400">{row.error}</span>
                              ) : (
                                <span className="text-emerald-400">Ready</span>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </>
          )}
        </div>

        {/* Footer */}
        <div className="flex items-center justify-end gap-2 border-t border-white/10 px-6 py-4">
          <button
            type="button"
            onClick={handleResetAndClose}
            className="rounded-xl border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-slate-300 transition hover:bg-white/10 hover:text-white"
          >
            {result ? "Done" : "Cancel"}
          </button>
          {!result && (
            <button
              type="button"
              disabled={submitting || validRows.length === 0}
              onClick={handleSubmit}
              className="rounded-xl bg-orange-500 px-4 py-2 text-xs font-semibold text-white transition hover:bg-orange-400 disabled:opacity-40"
            >
              {submitting
                ? "Sending..."
                : `Send ${validRows.length} invitation${validRows.length === 1 ? "" : "s"}`}
            </button>
          )}
        </div>
      </div>
    </div>
  );
}

