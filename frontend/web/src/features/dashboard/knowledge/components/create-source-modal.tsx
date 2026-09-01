"use client";

import { useState } from "react";
import { Button, Checkbox, Divider, Form, Input, InputNumber, Modal, Progress, Select, Steps, TreeSelect, Upload } from "antd";
import {
  CheckCircleFilled,
  CloseCircleFilled,
  DeleteOutlined,
  EyeOutlined,
  FilePdfOutlined,
  FolderAddOutlined,
  GithubOutlined,
  GlobalOutlined,
  InboxOutlined,
  ReloadOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { knowledgeFolderService } from "@/services/knowledge-folder.service";
import { knowledgeSourceService, type ConnectorKind, type CrawlMode } from "@/services/knowledge-source.service";
import type { ContentType } from "@/services/knowledge-content.service";
import { MAX_FILE_SIZE_BYTES, MAX_FILES, useFileUploadQueue, type FileUploadItem } from "../hooks/use-file-upload-queue";
import { CRAWL_MODE_OPTIONS, MAX_ALLOWED_DEPTH, MAX_ALLOWED_PAGES, buildWebsiteConfig } from "../lib/crawl-config";
import { buildGithubConfig, MAX_ALLOWED_GITHUB_FILES } from "../lib/github-config";
import { buildFolderTreeData } from "../lib/folder-tree";

const { Dragger } = Upload;

// D-UI1 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- nhãn phải nói
// rõ "public repo, không đăng nhập" NGAY tại điểm chọn, không đợi vào form
// mới thấy dòng chú thích. Người dùng phản hồi 2026-08-31: tưởng đây là
// "Connect GitHub account" (OAuth, chọn cả repo riêng tư) -- nhãn cũ "GitHub"
// trần trụi gây đúng hiểu lầm đó.
const CONNECTOR_LABELS: Record<ConnectorKind, string> = {
  WEBSITE_CRAWL: "Website",
  PDF_UPLOAD: "PDF file",
  GITHUB: "GitHub (public repo)",
};

const MAX_FILE_SIZE_LABEL = `${MAX_FILE_SIZE_BYTES / (1024 * 1024)}MB`;

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

interface CreateSourceModalProps {
  // F2 (knowledge-f2-sources-tabs-plan-v0.1.md §5 F2.4) -- CTA "Upload
  // document" ở card Documents mở modal với connector = PDF_UPLOAD sẵn.
  // Optional, mặc định WEBSITE_CRAWL giữ nguyên hành vi cũ.
  initialConnectorKind?: ConnectorKind;
  // F3 (knowledge-f3-unified-new-content-plan-v0.1.md §4.2 D6) -- bật khi
  // vào từ lưới chọn nguồn (đã chọn connector ở bước trước, hỏi lại là
  // thừa) -- ẩn dropdown "Source type", thay bằng dòng chữ tĩnh. 2 điểm
  // vào cũ (Sources CTA, trang Manage "New source") không truyền cờ này,
  // vẫn cho sửa lại như trước.
  lockConnectorKind?: boolean;
  onClose: () => void;
  // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md, D6/
  // D7) -- kèm sourceId+runId để nơi gọi seed activeRuns, cho
  // SourceProgressCell hiện tiến trình NGAY lúc vừa tạo. Cả 2 đều optional:
  // nhánh PDF batch (nhiều source/run 1 lúc, không có "1 runId duy nhất")
  // gọi onCreated() trống, giữ nguyên hành vi cũ.
  onCreated: (sourceId?: string, runId?: string) => void;
}

interface FormValues {
  connectorKind: ConnectorKind;
  name: string;
  url?: string; // WEBSITE_CRAWL
  // Giai đoạn E1 -- chỉ áp dụng khi connectorKind = WEBSITE_CRAWL.
  mode?: CrawlMode;
  maxPages?: number;
  maxDepth?: number;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  // Giai đoạn B4 -- chỉ áp dụng khi connectorKind = GITHUB.
  owner?: string;
  repo?: string;
  branch?: string;
  // Giai đoạn B7 -- để trống = backend tự dùng trần cứng (200).
  maxFiles?: number;
  contentType: ContentType;
  folderId?: string;
  // Giai đoạn G1 (knowledge-w1-master-execution-plan-v1.0.md, §DEC-1).
  autoPublish?: boolean;
  defaultFinEnabled?: boolean;
  defaultCopilotEnabled?: boolean;
}

function FileRow({
  item,
  onRemove,
  onRetry,
}: {
  item: FileUploadItem;
  onRemove: () => void;
  onRetry: () => void;
}) {
  return (
    <div className="flex items-center gap-3 rounded-lg border border-white/8 bg-white/[0.03] px-3 py-2.5 transition hover:bg-white/[0.05]">
      <FilePdfOutlined className="shrink-0 text-lg text-red-400/80" />

      <div className="min-w-0 flex-1">
        <div className="truncate text-sm text-slate-200" title={item.file.name}>
          {item.file.name}
        </div>
        <div className="mt-0.5 flex items-center gap-1.5 text-xs text-slate-500">
          <span>{formatBytes(item.file.size)}</span>
          {item.status === "queued" && <span>· Waiting…</span>}
          {item.status === "error" && (
            <span className="truncate text-red-400/90" title={item.error}>
              · {item.error}
            </span>
          )}
        </div>
      </div>

      <div className="flex shrink-0 items-center gap-2">
        {item.status === "uploading" && <Progress type="circle" percent={item.progress} size={26} />}

        {item.status === "done" && (
          <>
            <CheckCircleFilled className="text-base text-emerald-400" />
            <button
              type="button"
              className="text-slate-400 hover:text-white"
              title="Preview"
              onClick={() => window.open(item.url, "_blank", "noopener,noreferrer")}
            >
              <EyeOutlined />
            </button>
          </>
        )}

        {item.status === "error" && (
          <>
            <CloseCircleFilled className="text-base text-red-400" />
            <button type="button" className="text-slate-400 hover:text-white" title="Retry" onClick={onRetry}>
              <ReloadOutlined />
            </button>
          </>
        )}

        <button type="button" className="text-slate-500 hover:text-red-400" title="Remove" onClick={onRemove}>
          <DeleteOutlined />
        </button>
      </div>
    </div>
  );
}

// PDF_UPLOAD / WEBSITE_CRAWL / GITHUB (Giai đoạn B4, chỉ repo công khai --
// xem knowledge-b4-github-connector-plan-v0.1.md D1) là 3 connector thật.
// Confluence/Notion/Guru đã bỏ khỏi UI (không có backend, không có kế hoạch
// gần -- xem thảo luận 2026-08-31), không còn "coming soon" nào ở đây nữa.
export function CreateSourceModal({
  initialConnectorKind,
  lockConnectorKind,
  onClose,
  onCreated,
}: CreateSourceModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [connectorKind, setConnectorKind] = useState<ConnectorKind>(initialConnectorKind ?? "WEBSITE_CRAWL");
  const [isSubmitting, setIsSubmitting] = useState(false);
  const { items, addFiles, removeItem, retryItem, reset } = useFileUploadQueue();

  // Giai đoạn E1 -- wizard chỉ áp dụng cho WEBSITE_CRAWL (D làm crawl nhiều
  // trang cho connector này; PDF_UPLOAD giữ nguyên luồng batch-upload 1
  // bước, không có gì để "chế độ crawl" áp dụng lên).
  const [websiteStep, setWebsiteStep] = useState(0);
  const [crawlMode, setCrawlMode] = useState<CrawlMode>("SINGLE_PAGE");
  const websiteStepLabels = crawlMode === "SINGLE_PAGE" ? ["URL", "Mode", "Review"] : ["URL", "Mode", "Limits", "Review"];
  const currentStepLabel = websiteStepLabels[websiteStep];
  const isReviewStep = currentStepLabel === "Review";

  // F7 (knowledge-f7-source-folder-assignment-plan-v0.1.md §1) -- chọn
  // folder có sẵn HOẶC tạo mới ngay trong modal, áp dụng cho cả batch
  // (mọi source tạo ở lần submit này vào cùng 1 folder).
  const { folders, reload: reloadFolders } = useKnowledgeFolders();
  const [newFolderName, setNewFolderName] = useState("");
  const [isCreatingFolder, setIsCreatingFolder] = useState(false);
  const folderTreeData = buildFolderTreeData(folders);

  const handleCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) return;
    setIsCreatingFolder(true);
    try {
      // Tạo làm con của folder đang chọn trong dropdown (chưa chọn gì ->
      // tạo ở root) -- đúng ngữ nghĩa "tạo sub-folder ngay tại đây".
      const parentId = form.getFieldValue("folderId") ?? null;
      const created = await knowledgeFolderService.createFolder({ parentId, name });
      await reloadFolders();
      form.setFieldValue("folderId", created.id);
      setNewFolderName("");
      toast.success(`Folder "${created.name}" created`);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create folder");
    } finally {
      setIsCreatingFolder(false);
    }
  };

  // F6 (knowledge-f6-source-upload-plan-v0.1.md §3.4) -- mỗi file PDF là 1
  // KnowledgeSource riêng (mô hình backend vốn 1:1 fileUrl<->source), nên
  // đợi hết upload xong (done/error) rồi mới cho submit -- tránh bỏ sót
  // silent các file còn "queued"/"uploading" lúc đóng modal.
  const hasPendingUploads = items.some((it) => it.status === "uploading" || it.status === "queued");
  const doneItems = items.filter((it) => it.status === "done" && it.url);
  const pdfSubmitDisabled = connectorKind === "PDF_UPLOAD" && (hasPendingUploads || doneItems.length === 0);
  const atFileLimit = items.length >= MAX_FILES;
  const totalBytes = items.reduce((sum, it) => sum + it.file.size, 0);

  const handlePickFiles = (file: File) => {
    const rejected = addFiles([file]);
    for (const r of rejected) {
      toast.error(`${r.file.name}: ${r.reason}`);
    }
    return false; // luôn tự quản lý upload qua hàng đợi, không để antd tự upload
  };

  // F8 (knowledge-f8-source-content-visibility-plan-v0.1.md §1) -- tạo
  // source xong tự sync ngay (không bắt người dùng qua trang Manage bấm
  // Sync tay chỉ để lần đầu content xuất hiện). 3 trạng thái riêng: tạo+sync
  // đều thành -> "synced"; tạo được nhưng sync lỗi -> vẫn còn source, báo rõ
  // để tự Sync lại ở Manage; tạo thất bại hẳn -> "failed".
  interface CreateAndSyncResult {
    outcome: "synced" | "syncFailed" | "createFailed";
    sourceId?: string;
    // Giai đoạn B7 (D6) -- undefined nếu sync thất bại thẳng lúc gọi (không
    // có run nào để theo dõi) hoặc tạo source thất bại hẳn.
    runId?: string;
  }

  const createAndSyncOne = async (
    name: string,
    payload: {
      connectorKind: ConnectorKind;
      config: string;
      contentType: ContentType;
      folderId: string | null;
      autoPublish?: boolean;
      defaultFinEnabled?: boolean;
      defaultCopilotEnabled?: boolean;
    }
  ): Promise<CreateAndSyncResult> => {
    let created;
    try {
      created = await knowledgeSourceService.createSource({ ...payload, name });
    } catch {
      return { outcome: "createFailed" };
    }
    try {
      const { runId } = await knowledgeSourceService.syncSource(created.id);
      return { outcome: "synced", sourceId: created.id, runId };
    } catch {
      return { outcome: "syncFailed", sourceId: created.id };
    }
  };

  const reportBatchResult = (synced: number, syncFailed: number, createFailed: number) => {
    if (syncFailed === 0 && createFailed === 0) {
      toast.success(`${synced} source(s) created and synced`);
      return;
    }
    const parts = [`${synced} synced`];
    if (syncFailed > 0) parts.push(`${syncFailed} created but failed to sync`);
    if (createFailed > 0) parts.push(`${createFailed} failed to create`);
    if (synced === 0 && createFailed > 0 && syncFailed === 0) {
      toast.error(parts.join(", "));
    } else {
      toast.warning(`${parts.join(", ")} — retry sync from Manage sources if needed`);
    }
  };

  const submitPdfSources = async (values: FormValues) => {
    setIsSubmitting(true);
    let synced = 0;
    let syncFailed = 0;
    let createFailed = 0;

    // Pool giới hạn song song, cùng nguyên tắc với hàng đợi upload (F6 §3.2)
    // -- mỗi worker tạo XONG 1 file thì sync ngay file đó rồi mới nhận file
    // tiếp theo, không tách thành 2 pha (tạo hết rồi mới sync hết).
    const CREATE_CONCURRENCY = 3;
    let cursor = 0;
    const worker = async () => {
      while (cursor < doneItems.length) {
        const item = doneItems[cursor];
        cursor += 1;
        const name = item.file.name.replace(/\.pdf$/i, "");
        const result = await createAndSyncOne(name, {
          connectorKind: "PDF_UPLOAD",
          config: JSON.stringify({ fileUrl: item.url }),
          contentType: values.contentType,
          folderId: values.folderId ?? null,
          autoPublish: values.autoPublish,
          defaultFinEnabled: values.defaultFinEnabled,
          defaultCopilotEnabled: values.defaultCopilotEnabled,
        });
        if (result.outcome === "synced") synced += 1;
        else if (result.outcome === "syncFailed") syncFailed += 1;
        else createFailed += 1;
      }
    };
    await Promise.all(Array.from({ length: Math.min(CREATE_CONCURRENCY, doneItems.length) }, worker));
    setIsSubmitting(false);

    if (synced === 0 && syncFailed === 0 && createFailed > 0) {
      toast.error(`Failed to create ${createFailed} source(s)`);
      return;
    }
    reportBatchResult(synced, syncFailed, createFailed);
    // D7 -- batch nhiều source/run 1 lúc, không có "1 runId duy nhất" để
    // theo dõi -- giữ nguyên hành vi cũ (không tiến trình live).
    onCreated();
  };

  const submitWebsiteSource = async (values: FormValues) => {
    setIsSubmitting(true);
    const result = await createAndSyncOne(values.name.trim(), {
      connectorKind: "WEBSITE_CRAWL",
      config: JSON.stringify(buildWebsiteConfig(values)),
      contentType: values.contentType,
      folderId: values.folderId ?? null,
      autoPublish: values.autoPublish,
      defaultFinEnabled: values.defaultFinEnabled,
      defaultCopilotEnabled: values.defaultCopilotEnabled,
    });
    setIsSubmitting(false);

    if (result.outcome === "createFailed") {
      toast.error("Failed to create source");
      return;
    }
    if (result.outcome === "syncFailed") {
      toast.warning("Source created, but the first sync failed — retry from Manage sources");
    } else {
      // Giai đoạn B7 (D9) -- syncSource() trả 202 NGAY, sync còn chạy nền --
      // "and synced" (thì quá khứ) SAI ngay cả với SINGLE_PAGE, vì crawl vẫn
      // luôn chạy async, không đồng bộ xong trước khi toast này hiện.
      toast.success("Source created — syncing…");
    }
    onCreated(result.sourceId, result.runId);
  };

  const submitGithubSource = async (values: FormValues) => {
    setIsSubmitting(true);
    const result = await createAndSyncOne(values.name.trim(), {
      connectorKind: "GITHUB",
      config: JSON.stringify(buildGithubConfig(values)),
      contentType: values.contentType,
      folderId: values.folderId ?? null,
      autoPublish: values.autoPublish,
      defaultFinEnabled: values.defaultFinEnabled,
      defaultCopilotEnabled: values.defaultCopilotEnabled,
    });
    setIsSubmitting(false);

    if (result.outcome === "createFailed") {
      toast.error("Failed to create source");
      return;
    }
    if (result.outcome === "syncFailed") {
      toast.warning("Source created, but the first sync failed — retry from Manage sources");
    } else {
      toast.success("Source created — syncing…");
    }
    onCreated(result.sourceId, result.runId);
  };

  const handleFinish = async (values: FormValues) => {
    if (connectorKind === "PDF_UPLOAD") {
      await submitPdfSources(values);
      return;
    }
    if (connectorKind === "GITHUB") {
      await submitGithubSource(values);
      return;
    }
    await submitWebsiteSource(values);
  };

  // Trường của TỪNG bước wizard -- validate riêng bước hiện tại trước khi
  // cho Next, không đợi tới lúc submit mới báo lỗi ở 1 bước đã lùi qua.
  const fieldsForStep = (label: string): string[] => {
    switch (label) {
      case "URL":
        return ["name", "url"];
      case "Mode":
        return ["mode"];
      case "Limits":
        return ["maxPages", "maxDepth", "includePatterns", "excludePatterns"];
      default:
        return [];
    }
  };

  const handleWebsiteNext = async () => {
    try {
      await form.validateFields(fieldsForStep(currentStepLabel));
      setWebsiteStep((s) => s + 1);
    } catch {
      // antd tự hiện lỗi field ngay trong form -- không cần toast thêm.
    }
  };

  const handleModalOk = () => {
    if (connectorKind === "WEBSITE_CRAWL" && !isReviewStep) {
      handleWebsiteNext();
      return;
    }
    form.submit();
  };

  const resetWebsiteWizard = () => {
    setWebsiteStep(0);
    setCrawlMode("SINGLE_PAGE");
  };

  return (
    <Modal
      title="New source"
      open
      onCancel={onClose}
      onOk={handleModalOk}
      confirmLoading={isSubmitting}
      okButtonProps={{ disabled: pdfSubmitDisabled }}
      cancelButtonProps={{
        style: connectorKind === "WEBSITE_CRAWL" && websiteStep > 0 ? { marginRight: "auto" } : undefined,
      }}
      okText={
        connectorKind === "PDF_UPLOAD"
          ? `Create ${doneItems.length || ""} source(s)`.trim()
          : connectorKind === "WEBSITE_CRAWL"
            ? (isReviewStep ? "Create" : "Next")
            : "Create"
      }
      footer={(_, { OkBtn, CancelBtn }) =>
        connectorKind === "WEBSITE_CRAWL" && websiteStep > 0 ? (
          <>
            <Button onClick={() => setWebsiteStep((s) => s - 1)}>Back</Button>
            <CancelBtn />
            <OkBtn />
          </>
        ) : (
          <>
            <CancelBtn />
            <OkBtn />
          </>
        )
      }
      width={connectorKind === "PDF_UPLOAD" ? 640 : 560}
    >
      <Form
        form={form}
        layout="vertical"
        onFinish={handleFinish}
        initialValues={{
          connectorKind: initialConnectorKind ?? "WEBSITE_CRAWL",
          contentType: "PUBLIC_ARTICLE",
          mode: "SINGLE_PAGE",
          maxPages: 50,
          maxDepth: 3,
          pruneMissing: false,
          // Giai đoạn G1 -- mặc định tắt cả ba, không đổi hành vi cũ.
          autoPublish: false,
          defaultFinEnabled: false,
          defaultCopilotEnabled: false,
        }}
      >
        {lockConnectorKind ? (
          <>
            <div className="mb-4 flex items-center gap-2 text-sm text-slate-300">
              {connectorKind === "PDF_UPLOAD" ? (
                <FilePdfOutlined className="text-red-400/80" />
              ) : connectorKind === "GITHUB" ? (
                <GithubOutlined className="text-slate-300" />
              ) : (
                <GlobalOutlined className="text-slate-400" />
              )}
              Source type: <span className="font-medium text-white">{CONNECTOR_LABELS[connectorKind]}</span>
            </div>
            <Form.Item name="connectorKind" hidden>
              <Input />
            </Form.Item>
          </>
        ) : (
          <Form.Item name="connectorKind" label="Source type" rules={[{ required: true }]}>
            <Select
              onChange={(v) => {
                setConnectorKind(v);
                resetWebsiteWizard();
              }}
              options={[
                { value: "WEBSITE_CRAWL", label: "Website" },
                { value: "PDF_UPLOAD", label: "PDF file" },
                { value: "GITHUB", label: "GitHub (public repo, no login)" },
              ]}
            />
          </Form.Item>
        )}

        {connectorKind === "WEBSITE_CRAWL" && (
          <>
            <Steps
              size="small"
              current={websiteStep}
              items={websiteStepLabels.map((label) => ({ title: label }))}
              className="mb-5"
            />

            {/* Bước 1: URL — luôn render (form giữ giá trị qua các bước), chỉ
                ẩn/hiện bằng CSS để antd Form không mất field state. */}
            <div className={currentStepLabel === "URL" ? "" : "hidden"}>
              <Form.Item name="name" label="Name" rules={[{ required: true, message: "Enter a name" }]}>
                <Input placeholder="e.g. Product handbook" />
              </Form.Item>
              <Form.Item name="url" label="URL" rules={[{ required: true, type: "url", message: "Enter a valid URL" }]}>
                <Input placeholder="https://example.com/docs/" />
              </Form.Item>
            </div>

            {/* Bước 2: Mode */}
            <div className={currentStepLabel === "Mode" ? "" : "hidden"}>
              <Form.Item name="mode" label="Crawl mode" rules={[{ required: true }]}>
                <Select
                  onChange={(v: CrawlMode) => setCrawlMode(v)}
                  options={CRAWL_MODE_OPTIONS.map((o) => ({ value: o.value, label: o.label }))}
                />
              </Form.Item>
              <div className="rounded-lg border border-white/8 bg-white/[0.03] px-3 py-2.5 text-xs text-slate-400">
                {CRAWL_MODE_OPTIONS.find((o) => o.value === crawlMode)?.description}
              </div>
            </div>

            {/* Bước 3: Limits & patterns — chỉ khi mode != SINGLE_PAGE */}
            {crawlMode !== "SINGLE_PAGE" && (
              <div className={currentStepLabel === "Limits" ? "" : "hidden"}>
                <div className="grid grid-cols-2 gap-3">
                  <Form.Item
                    name="maxPages"
                    label="Max pages"
                    rules={[{ required: true, type: "number", min: 1, max: MAX_ALLOWED_PAGES }]}
                  >
                    <InputNumber className="!w-full" min={1} max={MAX_ALLOWED_PAGES} />
                  </Form.Item>
                  {crawlMode === "CRAWL" && (
                    <Form.Item
                      name="maxDepth"
                      label="Max depth"
                      rules={[{ required: true, type: "number", min: 0, max: MAX_ALLOWED_DEPTH }]}
                    >
                      <InputNumber className="!w-full" min={0} max={MAX_ALLOWED_DEPTH} />
                    </Form.Item>
                  )}
                </div>
                <div className="-mt-2 mb-4 text-xs text-slate-500">
                  Trần cứng: tối đa {MAX_ALLOWED_PAGES} trang{crawlMode === "CRAWL" ? `, sâu tối đa ${MAX_ALLOWED_DEPTH}` : ""}.
                </div>

                <Form.Item name="includePatterns" label="Only crawl URLs containing (optional)">
                  <Select mode="tags" open={false} placeholder="e.g. /docs/ — press Enter to add" tokenSeparators={[","]} />
                </Form.Item>
                <Form.Item name="excludePatterns" label="Skip URLs containing (optional)">
                  <Select mode="tags" open={false} placeholder="e.g. /blog/ — press Enter to add" tokenSeparators={[","]} />
                </Form.Item>

                <Form.Item name="pruneMissing" valuePropName="checked">
                  <Checkbox>
                    Archive pages no longer found on the site on future syncs
                  </Checkbox>
                </Form.Item>
              </div>
            )}
          </>
        )}

        {connectorKind === "PDF_UPLOAD" && (
          <Form.Item label="PDF files" required>
            <Dragger
              accept="application/pdf"
              multiple
              showUploadList={false}
              beforeUpload={handlePickFiles}
              disabled={atFileLimit}
              className="!bg-white/[0.02]"
            >
              <p className="mb-1 text-3xl text-slate-500">
                <InboxOutlined />
              </p>
              <p className="text-sm text-slate-300">
                {atFileLimit ? `Maximum ${MAX_FILES} files reached` : "Click or drag PDF files to this area"}
              </p>
              <p className="text-xs text-slate-500">
                Each file becomes its own source, named after the file — up to {MAX_FILES} files, {MAX_FILE_SIZE_LABEL}{" "}
                each.
              </p>
            </Dragger>

            {items.length > 0 && (
              <div className="mt-3">
                <div className="mb-2 flex items-center justify-between text-xs text-slate-500">
                  <span>
                    {items.length}/{MAX_FILES} files · {formatBytes(totalBytes)}
                  </span>
                  <button type="button" className="text-slate-400 hover:text-white" onClick={reset}>
                    Clear all
                  </button>
                </div>
                <div className="flex max-h-72 flex-col gap-2 overflow-y-auto pr-1">
                  {items.map((item) => (
                    <FileRow
                      key={item.id}
                      item={item}
                      onRemove={() => removeItem(item.id)}
                      onRetry={() => retryItem(item.id)}
                    />
                  ))}
                </div>
              </div>
            )}
          </Form.Item>
        )}

        {connectorKind === "GITHUB" && (
          <>
            <Form.Item name="name" label="Name" rules={[{ required: true, message: "Enter a name" }]}>
              <Input placeholder="e.g. Docs repo" />
            </Form.Item>
            <div className="grid grid-cols-2 gap-3">
              <Form.Item name="owner" label="Owner" rules={[{ required: true, message: "Enter the repo owner" }]}>
                <Input placeholder="octocat" />
              </Form.Item>
              <Form.Item name="repo" label="Repository" rules={[{ required: true, message: "Enter the repo name" }]}>
                <Input placeholder="hello-world" />
              </Form.Item>
            </div>
            <Form.Item name="branch" label="Branch" rules={[{ required: true, message: "Enter a branch" }]}>
              <Input placeholder="main" />
            </Form.Item>
            <div className="mb-4 rounded-lg border border-white/8 bg-white/[0.03] px-3 py-2.5 text-xs text-slate-400">
              Public repositories only. Syncs Markdown files (.md, .mdx by default) and skips unchanged files
              automatically.
            </div>

            <Form.Item name="includePatterns" label="Only sync paths containing (optional)">
              <Select mode="tags" open={false} placeholder="e.g. .md — press Enter to add" tokenSeparators={[","]} />
            </Form.Item>
            <Form.Item name="excludePatterns" label="Skip paths containing (optional)">
              <Select mode="tags" open={false} placeholder="e.g. /vendor/ — press Enter to add" tokenSeparators={[","]} />
            </Form.Item>
            <Form.Item name="pruneMissing" valuePropName="checked">
              <Checkbox>Archive articles for files no longer found in the repo on future syncs</Checkbox>
            </Form.Item>

            <Form.Item
              name="maxFiles"
              label="Max files per sync (optional)"
              rules={[{ type: "number", min: 1, max: MAX_ALLOWED_GITHUB_FILES }]}
            >
              <InputNumber
                className="!w-full"
                min={1}
                max={MAX_ALLOWED_GITHUB_FILES}
                placeholder={`Up to ${MAX_ALLOWED_GITHUB_FILES}`}
              />
            </Form.Item>
          </>
        )}

        {/* Review (Website) hoặc luôn hiện (PDF, GitHub): folder + content
            type. Với Website, đây là bước cuối cùng của wizard -- gộp cả
            tóm tắt config. */}
        <div className={connectorKind === "WEBSITE_CRAWL" && !isReviewStep ? "hidden" : ""}>
          {connectorKind === "WEBSITE_CRAWL" && (
            <Form.Item shouldUpdate className="mb-4">
              {() => {
                const values = form.getFieldsValue();
                const config = buildWebsiteConfig(values as FormValues);
                return (
                  <div className="rounded-lg border border-white/8 bg-white/[0.03] px-3 py-2.5 text-xs text-slate-300">
                    <div className="mb-1 font-medium text-slate-200">{values.name}</div>
                    <div className="truncate text-slate-400">{config.url}</div>
                    <div className="mt-1.5 flex flex-wrap gap-x-3 gap-y-1 text-slate-500">
                      <span>Mode: {config.mode ?? "SINGLE_PAGE"}</span>
                      {config.maxPages != null && <span>Max {config.maxPages} pages</span>}
                      {config.maxDepth != null && <span>Depth {config.maxDepth}</span>}
                      {config.pruneMissing && <span>Auto-archive missing pages</span>}
                    </div>
                  </div>
                );
              }}
            </Form.Item>
          )}

          <Form.Item name="folderId" label="Folder">
            <TreeSelect
              allowClear
              showSearch
              treeDefaultExpandAll
              placeholder="No folder (uncategorized)"
              treeData={folderTreeData}
              treeNodeFilterProp="title"
              popupRender={(menu) => (
                <>
                  {menu}
                  {folders.length === 0 && (
                    <div className="px-2 py-3 text-center text-xs text-slate-500">No folders yet — create one below</div>
                  )}
                  <Divider style={{ margin: "8px 0" }} />
                  <div className="flex gap-2 px-2 pb-2" onKeyDown={(e) => e.stopPropagation()}>
                    <Input
                      size="small"
                      placeholder="New folder name"
                      value={newFolderName}
                      onChange={(e) => setNewFolderName(e.target.value)}
                      onPressEnter={handleCreateFolder}
                    />
                    <Button
                      size="small"
                      type="text"
                      icon={<FolderAddOutlined />}
                      loading={isCreatingFolder}
                      disabled={!newFolderName.trim()}
                      onClick={handleCreateFolder}
                    >
                      Add
                    </Button>
                  </div>
                </>
              )}
            />
          </Form.Item>
          <div className="-mt-3 mb-4 text-xs text-slate-500">
            {connectorKind === "PDF_UPLOAD" ? "Applies to every file created in this batch." : "Applies to this source."}
          </div>

          <Form.Item name="contentType" label="Creates content of type" rules={[{ required: true }]}>
            <Select
              options={[
                { value: "PUBLIC_ARTICLE", label: "Public article" },
                { value: "INTERNAL_ARTICLE", label: "Internal article" },
                { value: "SNIPPET", label: "Snippet" },
              ]}
            />
          </Form.Item>

          {/* Giai đoạn G1 (knowledge-w1-master-execution-plan-v1.0.md,
              §Ràng buộc bắt buộc của G1/G2) -- cảnh báo NGUYÊN VĂN theo kế
              hoạch, không phải diễn giải lại. Rào an toàn bắt buộc phải làm
              cùng lúc với backend, không hoãn. */}
          <Form.Item name="autoPublish" valuePropName="checked" className="mb-1">
            <Checkbox>Automatically publish content from this source</Checkbox>
          </Form.Item>
          <div className="-mt-1 mb-4 rounded-lg border border-amber-400/20 bg-amber-400/[0.06] px-3 py-2.5 text-xs text-amber-200/90">
            Nội dung từ nguồn này sẽ được xuất bản và dùng để trả lời khách hàng mà không qua duyệt tay.
          </div>

          <Form.Item shouldUpdate={(prev, cur) => prev.autoPublish !== cur.autoPublish} className="mb-0">
            {() =>
              form.getFieldValue("autoPublish") ? (
                <div className="mb-4 flex flex-col gap-1 pl-1">
                  <Form.Item name="defaultFinEnabled" valuePropName="checked" className="mb-0">
                    <Checkbox>Enable for Fin (AI agent)</Checkbox>
                  </Form.Item>
                  <Form.Item name="defaultCopilotEnabled" valuePropName="checked" className="mb-0">
                    <Checkbox>Enable for Copilot</Checkbox>
                  </Form.Item>
                </div>
              ) : null
            }
          </Form.Item>
        </div>
      </Form>
    </Modal>
  );
}
