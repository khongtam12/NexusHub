"use client";

import { useState } from "react";
import { Button, Divider, Form, Input, Modal, Progress, Select, TreeSelect, Upload } from "antd";
import {
  CheckCircleFilled,
  CloseCircleFilled,
  DeleteOutlined,
  EyeOutlined,
  FilePdfOutlined,
  FolderAddOutlined,
  GlobalOutlined,
  InboxOutlined,
  ReloadOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { knowledgeFolderService, type FolderResponse } from "@/services/knowledge-folder.service";
import { knowledgeSourceService, type ConnectorKind } from "@/services/knowledge-source.service";
import type { ContentType } from "@/services/knowledge-content.service";
import { MAX_FILE_SIZE_BYTES, MAX_FILES, useFileUploadQueue, type FileUploadItem } from "../hooks/use-file-upload-queue";

const { Dragger } = Upload;

// F8 (knowledge-f8-source-content-visibility-plan-v0.1.md §2) -- cây thật
// (expand/collapse) thay cho Select phẳng thụt lề bằng text của F7 -- cùng
// khuôn `buildMoveTreeOptions` đã có ở knowledge-nav-sidebar.tsx.
interface FolderTreeNode {
  value: string;
  // Giữ title là string thuần -- antd TreeSelect không expose showTreeIcon
  // qua public props (che khỏi RcTreeSelectProps trong chính type định
  // nghĩa của nó), nên node-level icon không có tác dụng ở TreeSelect (khác
  // Tree ở sidebar). String title cũng để showSearch lọc đúng theo tên.
  title: string;
  children?: FolderTreeNode[];
}

function buildFolderTreeData(folders: FolderResponse[]): FolderTreeNode[] {
  const byParent = new Map<string, FolderResponse[]>();
  for (const f of folders) {
    const key = f.parentId ?? "__root__";
    if (!byParent.has(key)) byParent.set(key, []);
    byParent.get(key)!.push(f);
  }
  const sortRows = (rows: FolderResponse[]) => [...rows].sort((a, b) => a.sortOrder - b.sortOrder);

  function toNode(f: FolderResponse): FolderTreeNode {
    const children = sortRows(byParent.get(f.id) ?? []).map(toNode);
    return {
      value: f.id,
      title: f.name,
      children: children.length > 0 ? children : undefined,
    };
  }

  return sortRows(byParent.get("__root__") ?? []).map(toNode);
}

const CONNECTOR_LABELS: Record<ConnectorKind, string> = {
  WEBSITE_CRAWL: "Website",
  PDF_UPLOAD: "PDF file",
  CONFLUENCE: "Confluence",
  NOTION: "Notion",
  GURU: "Guru",
  ZENDESK: "Zendesk",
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
  // Không nơi nào dùng tới source vừa tạo (cả 2 nơi gọi chỉ đóng modal +
  // reload danh sách) -- bỏ tham số để khỏi phải bịa 1 SourceResponse giả
  // cho nhánh nhiều file (F6, knowledge-f6-source-upload-plan-v0.1.md §2).
  onCreated: () => void;
}

interface FormValues {
  connectorKind: ConnectorKind;
  name: string;
  url?: string; // WEBSITE_CRAWL
  contentType: ContentType;
  folderId?: string;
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

// PDF_UPLOAD / WEBSITE_CRAWL là 2 connector duy nhất P1 hỗ trợ — 4 connector
// OAuth còn lại hoãn có chủ đích (knowledge-epic6-external-sync-plan-v0.1.md
// §6), disable trong Select kèm ghi chú thay vì ẩn hẳn.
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
  const createAndSyncOne = async (
    name: string,
    payload: { connectorKind: ConnectorKind; config: string; contentType: ContentType; folderId: string | null }
  ): Promise<"synced" | "syncFailed" | "createFailed"> => {
    let created;
    try {
      created = await knowledgeSourceService.createSource({ ...payload, name });
    } catch {
      return "createFailed";
    }
    try {
      await knowledgeSourceService.syncSource(created.id);
      return "synced";
    } catch {
      return "syncFailed";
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
        const outcome = await createAndSyncOne(name, {
          connectorKind: "PDF_UPLOAD",
          config: JSON.stringify({ fileUrl: item.url }),
          contentType: values.contentType,
          folderId: values.folderId ?? null,
        });
        if (outcome === "synced") synced += 1;
        else if (outcome === "syncFailed") syncFailed += 1;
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
    onCreated();
  };

  const handleFinish = async (values: FormValues) => {
    if (connectorKind === "PDF_UPLOAD") {
      await submitPdfSources(values);
      return;
    }

    setIsSubmitting(true);
    const outcome = await createAndSyncOne(values.name.trim(), {
      connectorKind,
      config: JSON.stringify({ url: values.url }),
      contentType: values.contentType,
      folderId: values.folderId ?? null,
    });
    setIsSubmitting(false);

    if (outcome === "createFailed") {
      toast.error("Failed to create source");
      return;
    }
    if (outcome === "syncFailed") {
      toast.warning("Source created, but the first sync failed — retry from Manage sources");
    } else {
      toast.success("Source created and synced");
    }
    onCreated();
  };

  return (
    <Modal
      title="New source"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okButtonProps={{ disabled: pdfSubmitDisabled }}
      okText={connectorKind === "PDF_UPLOAD" ? `Create ${doneItems.length || ""} source(s)`.trim() : "Create"}
      width={connectorKind === "PDF_UPLOAD" ? 640 : 520}
    >
      <Form
        form={form}
        layout="vertical"
        onFinish={handleFinish}
        initialValues={{ connectorKind: initialConnectorKind ?? "WEBSITE_CRAWL", contentType: "PUBLIC_ARTICLE" }}
      >
        {lockConnectorKind ? (
          <>
            <div className="mb-4 flex items-center gap-2 text-sm text-slate-300">
              {connectorKind === "PDF_UPLOAD" ? (
                <FilePdfOutlined className="text-red-400/80" />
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
              onChange={(v) => setConnectorKind(v)}
              options={[
                { value: "WEBSITE_CRAWL", label: "Website (1 page)" },
                { value: "PDF_UPLOAD", label: "PDF file" },
                { value: "CONFLUENCE", label: "Confluence (coming soon)", disabled: true },
                { value: "NOTION", label: "Notion (coming soon)", disabled: true },
                { value: "GURU", label: "Guru (coming soon)", disabled: true },
                { value: "ZENDESK", label: "Zendesk (coming soon)", disabled: true },
              ]}
            />
          </Form.Item>
        )}

        {connectorKind === "WEBSITE_CRAWL" && (
          <>
            <Form.Item name="name" label="Name" rules={[{ required: true, message: "Enter a name" }]}>
              <Input placeholder="e.g. Product handbook" />
            </Form.Item>
            <Form.Item name="url" label="URL" rules={[{ required: true, type: "url", message: "Enter a valid URL" }]}>
              <Input placeholder="https://example.com/docs/page" />
            </Form.Item>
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
      </Form>
    </Modal>
  );
}
