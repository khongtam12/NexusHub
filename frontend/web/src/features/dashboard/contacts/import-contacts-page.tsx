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
  NEW: { color: "green", label: "Mới" },
  DUPLICATE: { color: "orange", label: "Trùng email/phone" },
  DUPLICATE_IN_FILE: { color: "gold", label: "Trùng trong file" },
  INVALID: { color: "red", label: "Không hợp lệ" },
};

const FIELD_LABELS: Record<FieldKey, string> = {
  name: "Tên",
  phone: "SĐT",
  companyName: "Công ty",
};

/** Nhung field CSV co gia tri va khac voi gia tri hien tai cua contact da khop - la nhung gi UPDATE thuc su se doi. */
function getDiffFields(row: ImportRowResult): { field: FieldKey; oldValue: string; newValue: string }[] {
  const pairs: [FieldKey, string | undefined, string | undefined][] = [
    ["name", row.matchedContactName, row.name],
    ["phone", row.matchedContactPhone, row.phone],
    ["companyName", row.matchedContactCompanyName, row.companyName],
  ];
  return pairs
    .filter(([, oldValue, newValue]) => !!newValue && newValue !== oldValue)
    .map(([field, oldValue, newValue]) => ({ field, oldValue: oldValue || "(trống)", newValue: newValue as string }));
}

export function ImportContactsPage() {
  const router = useRouter();
  const [step, setStep] = useState<"upload" | "preview" | "result">("upload");
  const [isLoading, setIsLoading] = useState(false);
  const [preview, setPreview] = useState<ImportPreviewResponse | null>(null);
  // Mac dinh SKIP cho moi dong trung email - khong bao gio tu dong tao ban ghi
  // trung hoac tu dong ghi de, nguoi dung phai chu dong doi sang UPDATE.
  const [decisions, setDecisions] = useState<Record<number, DuplicateDecision>>({});
  // Field nao duoc tick de ghi de khi UPDATE - mac dinh tick san cac field co
  // khac biet giua CSV va DB, nguoi dung bo tick field nao muon giu nguyen.
  const [fieldSelections, setFieldSelections] = useState<Record<number, Set<FieldKey>>>({});
  const [result, setResult] = useState<ImportCommitResult | null>(null);

  const handleDownloadTemplate = () => {
    // BOM + charset=utf-8 de Excel doc dung chu tieng Viet trong file mau,
    // dong bo voi cach export.csv cua backend ghi BOM.
    // Chi dua 4 cot pho bien vao file mau - "status"/"type" la optional (mac dinh
    // ACTIVE/IDENTIFIED neu bo trong), dien san gia tri mac dinh vao mau se khien
    // nguoi dung tuong nham la bat buoc phai co 2 cot nay.
    const header = "name,email,phone,company";
    const example = "Nguyễn Văn A,nguyenvana@example.com,0901234567,Công ty TNHH Ví Dụ";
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
        toast.error("Không đọc được file CSV — kiểm tra định dạng");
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
        // Dong trung trong chinh file CSV luon bi bo qua - khong cho chon CREATE hay
        // UPDATE de tranh 2 dong cung email/phone trong 1 lan import ghi de lan nhau.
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
      toast.error("Không thực hiện được import");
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
          <h1 className="text-lg font-bold tracking-tight text-white">Import contact từ CSV</h1>
        </div>
        <div className="flex items-center gap-2">
          {step === "preview" && (
            <>
              <Link href="/dashboard/contacts">
                <Button>Huỷ</Button>
              </Link>
              <Button type="primary" loading={isLoading} onClick={handleCommit}>
                Import {commitRows.length} dòng
              </Button>
            </>
          )}
          {step === "result" && (
            <Button type="primary" onClick={() => router.push("/dashboard/contacts")}>
              Xong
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
              <p className="ant-upload-text">Kéo thả hoặc click để chọn file CSV</p>
              <p className="ant-upload-hint text-slate-500">
                Cột hỗ trợ: name, email, phone, company (hoặc companyName). Cần có email hoặc phone hợp lệ (phone: 8-15
                chữ số, có thể có dấu + ở đầu) — dòng sai định dạng sẽ bị đánh dấu &quot;Không hợp lệ&quot; ở bước xem
                trước.
              </p>
            </Upload.Dragger>
            <div className="flex justify-center">
              <Button type="link" size="small" onClick={handleDownloadTemplate}>
                Tải file mẫu (.csv)
              </Button>
            </div>
          </div>
        )}

        {step === "preview" && preview && (
          <div className="space-y-3">
            <Alert
              type="info"
              showIcon
              message={`${preview.newCount} mới · ${preview.duplicateCount} trùng với contact đã có · ${preview.duplicateInFileCount} trùng trong file · ${preview.invalidCount} không hợp lệ`}
              description="Dòng trùng mặc định được BỎ QUA (không tạo bản ghi mới, không ghi đè) — tự chọn 'Cập nhật' và tick field muốn ghi đè cho từng dòng nếu muốn gộp dữ liệu vào contact đã có. Dòng trùng lặp trong cùng file CSV luôn bị bỏ qua để tránh 2 dòng ghi đè lẫn nhau."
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
                  title: "Trạng thái",
                  key: "status",
                  width: 130,
                  render: (_, row) => <Tag color={STATUS_TAG[row.status].color}>{STATUS_TAG[row.status].label}</Tag>,
                },
                {
                  title: "Quyết định",
                  key: "decision",
                  width: 300,
                  render: (_, row) => {
                    if (row.status === "NEW") return <span className="text-xs text-slate-500">Tạo mới</span>;
                    if (row.status === "INVALID") {
                      return <span className="text-xs text-red-400">{row.errors?.join(", ") || "Lỗi dữ liệu"}</span>;
                    }
                    if (row.status === "DUPLICATE_IN_FILE") {
                      return (
                        <span className="text-xs text-amber-500">
                          Trùng dòng #{row.duplicateOfRowIndex} trong file — sẽ bỏ qua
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
                            { value: "SKIP", label: `Bỏ qua (giữ ${row.matchedContactName || "contact cũ"})` },
                            { value: "UPDATE", label: `Cập nhật ${row.matchedContactName || "contact đã có"}` },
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
                            <span className="text-[11px] text-slate-500">Không có field nào khác biệt để cập nhật</span>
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
              message={`Đã tạo ${result.created} · cập nhật ${result.updated} · bỏ qua ${result.skipped} · lỗi ${result.failed}`}
            />
            {result.errors.length > 0 && (
              <Table
                rowKey="rowIndex"
                size="small"
                dataSource={result.errors}
                pagination={false}
                columns={[
                  { title: "#", dataIndex: "rowIndex", key: "rowIndex", width: 60 },
                  { title: "Lỗi", dataIndex: "message", key: "message" },
                ]}
              />
            )}
          </div>
        )}
      </div>
    </div>
  );
}
