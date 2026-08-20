"use client";

import { useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import { Alert, Button, Checkbox, Select, Table, Tag, Upload } from "antd";
import { ArrowLeftOutlined, InboxOutlined } from "@ant-design/icons";
import type { UploadProps } from "antd";
import { toast } from "@/components/ui/toast";
import {
  contactService,
  type ImportCommitResult,
  type ImportCommitRow,
  type ImportPreviewResponse,
  type ImportRowResult,
} from "@/services/contact.service";

type DuplicateDecision = "SKIP" | "UPDATE";
type FieldKey = "name" | "phone" | "companyName";

const STATUS_TAG: Record<ImportRowResult["status"], { color: string; label: string }> = {
  NEW: { color: "green", label: "New" },
  DUPLICATE: { color: "orange", label: "Duplicate email/phone" },
  DUPLICATE_IN_FILE: { color: "gold", label: "Duplicate in file" },
  INVALID: { color: "red", label: "Invalid" },
};

const FIELD_LABELS: Record<FieldKey, string> = {
  name: "Name",
  phone: "Phone",
  companyName: "Company",
};

/** CSV fields that have a value and differ from the matched contact's current value - what UPDATE actually changes. */
function getDiffFields(row: ImportRowResult): { field: FieldKey; oldValue: string; newValue: string }[] {
  const pairs: [FieldKey, string | undefined, string | undefined][] = [
    ["name", row.matchedContactName, row.name],
    ["phone", row.matchedContactPhone, row.phone],
    ["companyName", row.matchedContactCompanyName, row.companyName],
  ];
  return pairs
    .filter(([, oldValue, newValue]) => !!newValue && newValue !== oldValue)
    .map(([field, oldValue, newValue]) => ({ field, oldValue: oldValue || "(empty)", newValue: newValue as string }));
}

export function ImportContactsPage() {
  const router = useRouter();
  const [step, setStep] = useState<"upload" | "preview" | "result">("upload");
  const [isLoading, setIsLoading] = useState(false);
  const [preview, setPreview] = useState<ImportPreviewResponse | null>(null);
  // Default to SKIP for every duplicate row - never auto-create a duplicate record
  // or auto-overwrite; the user must explicitly switch to UPDATE.
  const [decisions, setDecisions] = useState<Record<number, DuplicateDecision>>({});
  // Which fields are checked to overwrite on UPDATE - fields that differ between
  // the CSV and the DB are checked by default; uncheck a field to keep it as-is.
  const [fieldSelections, setFieldSelections] = useState<Record<number, Set<FieldKey>>>({});
  const [result, setResult] = useState<ImportCommitResult | null>(null);

  const handleDownloadTemplate = () => {
    // BOM + charset=utf-8 so Excel reads the sample file's text correctly,
    // matching how the backend's export.csv writes a BOM.
    // Only the 4 common columns go into the template - "status"/"type" are
    // optional (default to ACTIVE/IDENTIFIED when omitted); pre-filling the
    // default values in the template would make users think they're required.
    const header = "name,email,phone,company";
    const example = "Jane Doe,jane.doe@example.com,0901234567,Example Co., Ltd.";
    const csv = "\uFEFF" + [header, example].join("\r\n") + "\r\n";
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = "contacts-import-template.csv";
    link.click();
    URL.revokeObjectURL(url);
  };

  const handleFile: UploadProps["beforeUpload"] = (file) => {
    setIsLoading(true);
    contactService
      .previewImport(file)
      .then((data) => {
        setPreview(data);
        const defaults: Record<number, DuplicateDecision> = {};
        data.rows.forEach((row) => {
          if (row.status === "DUPLICATE") defaults[row.rowIndex] = "SKIP";
        });
        setDecisions(defaults);
        setFieldSelections({});
        setStep("preview");
      })
      .catch((err) => {
        console.error("Failed to preview import file", err);
        toast.error("Could not read the CSV file — check the format");
      })
      .finally(() => setIsLoading(false));
    return false;
  };

  const handleDecisionChange = (row: ImportRowResult, value: DuplicateDecision) => {
    setDecisions((prev) => ({ ...prev, [row.rowIndex]: value }));
    if (value === "UPDATE" && !fieldSelections[row.rowIndex]) {
      const diffFields = getDiffFields(row).map((d) => d.field);
      setFieldSelections((prev) => ({ ...prev, [row.rowIndex]: new Set(diffFields) }));
    }
  };

  const toggleField = (row: ImportRowResult, field: FieldKey, checked: boolean) => {
    setFieldSelections((prev) => {
      const current = prev[row.rowIndex] ?? new Set(getDiffFields(row).map((d) => d.field));
      const next = new Set(current);
      if (checked) next.add(field);
      else next.delete(field);
      return { ...prev, [row.rowIndex]: next };
    });
  };

  const commitRows: ImportCommitRow[] = useMemo(() => {
    if (!preview) return [];
    return preview.rows
      .filter((row) => row.status !== "INVALID")
      .map((row) => {
        // Rows duplicated within the CSV itself are always skipped - CREATE/UPDATE
        // are not offered, to avoid two rows with the same email/phone overwriting
        // each other in a single import.
        const decision: ImportCommitRow["decision"] =
          row.status === "NEW" ? "CREATE" : row.status === "DUPLICATE_IN_FILE" ? "SKIP" : decisions[row.rowIndex] ?? "SKIP";
        const fieldsToUpdate =
          decision === "UPDATE"
            ? Array.from(fieldSelections[row.rowIndex] ?? new Set(getDiffFields(row).map((d) => d.field)))
            : undefined;
        return {
          rowIndex: row.rowIndex,
          name: row.name,
          email: row.email,
          phone: row.phone,
          companyName: row.companyName,
          decision,
          matchedContactId: row.matchedContactId,
          fieldsToUpdate,
        };
      });
  }, [preview, decisions, fieldSelections]);

  const handleCommit = async () => {
    try {
      setIsLoading(true);
      const data = await contactService.commitImport(commitRows);
      setResult(data);
      setStep("result");
    } catch (err) {
      console.error("Failed to commit import", err);
      toast.error("Could not run the import");
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <Link
            href="/dashboard/contacts"
            className="flex h-8 w-8 items-center justify-center rounded-lg text-slate-400 hover:bg-white/5 hover:text-white"
          >
            <ArrowLeftOutlined />
          </Link>
          <h1 className="text-lg font-bold tracking-tight text-white">Import contacts from CSV</h1>
        </div>
        <div className="flex items-center gap-2">
          {step === "preview" && (
            <>
              <Link href="/dashboard/contacts">
                <Button>Cancel</Button>
              </Link>
              <Button type="primary" loading={isLoading} onClick={handleCommit}>
                Import {commitRows.length} row(s)
              </Button>
            </>
          )}
          {step === "result" && (
            <Button type="primary" onClick={() => router.push("/dashboard/contacts")}>
              Done
            </Button>
          )}
        </div>
      </div>

      <div className="flex-1 overflow-y-auto p-6">
        {step === "upload" && (
          <div className="mx-auto max-w-2xl space-y-3">
            <Upload.Dragger accept=".csv" showUploadList={false} beforeUpload={handleFile} disabled={isLoading}>
              <p className="ant-upload-drag-icon">
                <InboxOutlined />
              </p>
              <p className="ant-upload-text">Drag and drop or click to select a CSV file</p>
              <p className="ant-upload-hint text-slate-500">
                Supported columns: name, email, phone, company (or companyName). Requires a valid email or phone
                (phone: 8-15 digits, optionally starting with +) — rows with an invalid format will be flagged
                &quot;Invalid&quot; in the preview step.
              </p>
            </Upload.Dragger>
            <div className="flex justify-center">
              <Button type="link" size="small" onClick={handleDownloadTemplate}>
                Download sample file (.csv)
              </Button>
            </div>
          </div>
        )}

        {step === "preview" && preview && (
          <div className="space-y-3">
            <Alert
              type="info"
              showIcon
              message={`${preview.newCount} new · ${preview.duplicateCount} duplicate of an existing contact · ${preview.duplicateInFileCount} duplicate in file · ${preview.invalidCount} invalid`}
              description="Duplicate rows are SKIPPED by default (no new record created, nothing overwritten) — pick 'Update' and check the fields to overwrite on a row if you want to merge its data into the existing contact. Rows duplicated within the same CSV file are always skipped to avoid two rows overwriting each other."
            />
            <Table<ImportRowResult>
              rowKey="rowIndex"
              dataSource={preview.rows}
              size="small"
              pagination={preview.rows.length > 20 ? { pageSize: 20 } : false}
              scroll={{ y: "calc(100vh - 380px)" }}
              columns={[
                { title: "#", dataIndex: "rowIndex", key: "rowIndex", width: 50 },
                { title: "Name", dataIndex: "name", key: "name", render: (v?: string) => v || "-" },
                { title: "Email", dataIndex: "email", key: "email", render: (v?: string) => v || "-" },
                { title: "Company", dataIndex: "companyName", key: "companyName", render: (v?: string) => v || "-" },
                {
                  title: "Status",
                  key: "status",
                  width: 130,
                  render: (_, row) => <Tag color={STATUS_TAG[row.status].color}>{STATUS_TAG[row.status].label}</Tag>,
                },
                {
                  title: "Decision",
                  key: "decision",
                  width: 300,
                  render: (_, row) => {
                    if (row.status === "NEW") return <span className="text-xs text-slate-500">Create new</span>;
                    if (row.status === "INVALID") {
                      return <span className="text-xs text-red-400">{row.errors?.join(", ") || "Invalid data"}</span>;
                    }
                    if (row.status === "DUPLICATE_IN_FILE") {
                      return (
                        <span className="text-xs text-amber-500">
                          Duplicate of row #{row.duplicateOfRowIndex} in file — will be skipped
                        </span>
                      );
                    }
                    const decision = decisions[row.rowIndex] ?? "SKIP";
                    const diffFields = getDiffFields(row);
                    const selected = fieldSelections[row.rowIndex];
                    return (
                      <div className="space-y-1">
                        <Select<DuplicateDecision>
                          size="small"
                          className="w-full"
                          value={decision}
                          onChange={(value) => handleDecisionChange(row, value)}
                          options={[
                            { value: "SKIP", label: `Skip (keep ${row.matchedContactName || "existing contact"})` },
                            { value: "UPDATE", label: `Update ${row.matchedContactName || "existing contact"}` },
                          ]}
                        />
                        {decision === "UPDATE" &&
                          (diffFields.length > 0 ? (
                            <div className="rounded border border-slate-700 p-1.5 space-y-1">
                              {diffFields.map((d) => (
                                <Checkbox
                                  key={d.field}
                                  className="w-full text-[11px] text-slate-400"
                                  checked={selected ? selected.has(d.field) : true}
                                  onChange={(e) => toggleField(row, d.field, e.target.checked)}
                                >
                                  <span className="text-slate-300">{FIELD_LABELS[d.field]}:</span>{" "}
                                  <span className="line-through">{d.oldValue}</span>{" "}
                                  <span className="text-emerald-400">→ {d.newValue}</span>
                                </Checkbox>
                              ))}
                            </div>
                          ) : (
                            <span className="text-[11px] text-slate-500">No fields differ, nothing to update</span>
                          ))}
                      </div>
                    );
                  },
                },
              ]}
            />
          </div>
        )}

        {step === "result" && result && (
          <div className="mx-auto max-w-3xl space-y-3">
            <Alert
              type={result.failed > 0 ? "warning" : "success"}
              showIcon
              message={`Created ${result.created} · updated ${result.updated} · skipped ${result.skipped} · failed ${result.failed}`}
            />
            {result.errors.length > 0 && (
              <Table
                rowKey="rowIndex"
                size="small"
                dataSource={result.errors}
                pagination={false}
                columns={[
                  { title: "#", dataIndex: "rowIndex", key: "rowIndex", width: 60 },
                  { title: "Error", dataIndex: "message", key: "message" },
                ]}
              />
            )}
          </div>
        )}
      </div>
    </div>
  );
}
