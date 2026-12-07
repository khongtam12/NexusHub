"use client";

import { useState } from "react";
import {
  Button,
  Checkbox,
  Divider,
  Form,
  Input,
  InputNumber,
  Modal,
  Progress,
  Select,
  Steps,
  TreeSelect,
  Upload,
} from "antd";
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
import {
  knowledgeSourceService,
  type ConnectorKind,
  type CrawlMode,
} from "@/services/knowledge-source.service";
import type { ContentType } from "@/services/knowledge-content.service";
import {
  MAX_FILE_SIZE_BYTES,
  MAX_FILES,
  useFileUploadQueue,
  type FileUploadItem,
} from "../hooks/use-file-upload-queue";
import {
  CRAWL_MODE_OPTIONS,
  MAX_ALLOWED_DEPTH,
  MAX_ALLOWED_PAGES,
  buildWebsiteConfig,
} from "../lib/crawl-config";
import {
  buildGithubConfig,
  MAX_ALLOWED_GITHUB_FILES,
} from "../lib/github-config";
import { buildFolderTreeData } from "../lib/folder-tree";

const { Dragger } = Upload;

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
  initialConnectorKind?: ConnectorKind;
  lockConnectorKind?: boolean;
  initialFolderId?: string | null;
  onClose: () => void;
  onCreated: (
    sourceId?: string,
    runId?: string,
    startedRuns?: Array<{ sourceId: string; runId: string }>,
  ) => void;
}

interface FormValues {
  connectorKind: ConnectorKind;
  name: string;
  url?: string;
  mode?: CrawlMode;
  maxPages?: number;
  maxDepth?: number;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  owner?: string;
  repo?: string;
  branch?: string;
  maxFiles?: number;
  contentType: ContentType;
  folderId?: string;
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
        {item.status === "uploading" && (
          <Progress type="circle" percent={item.progress} size={26} />
        )}

        {item.status === "done" && (
          <>
            <CheckCircleFilled className="text-base text-emerald-400" />
            <button
              type="button"
              className="text-slate-400 hover:text-white"
              title="Preview"
              onClick={() =>
                window.open(item.url, "_blank", "noopener,noreferrer")
              }
            >
              <EyeOutlined />
            </button>
          </>
        )}

        {item.status === "error" && (
          <>
            <CloseCircleFilled className="text-base text-red-400" />
            <button
              type="button"
              className="text-slate-400 hover:text-white"
              title="Retry"
              onClick={onRetry}
            >
              <ReloadOutlined />
            </button>
          </>
        )}

        <button
          type="button"
          className="text-slate-500 hover:text-red-400"
          title="Remove"
          onClick={onRemove}
        >
          <DeleteOutlined />
        </button>
      </div>
    </div>
  );
}

export function CreateSourceModal({
  initialConnectorKind,
  lockConnectorKind,
  initialFolderId,
  onClose,
  onCreated,
}: CreateSourceModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [connectorKind, setConnectorKind] = useState<ConnectorKind>(
    initialConnectorKind ?? "WEBSITE_CRAWL",
  );
  const [isSubmitting, setIsSubmitting] = useState(false);
  const { items, addFiles, removeItem, retryItem, reset } =
    useFileUploadQueue();

  const [websiteStep, setWebsiteStep] = useState(0);
  const [crawlMode, setCrawlMode] = useState<CrawlMode>("SINGLE_PAGE");
  const websiteStepLabels =
    crawlMode === "SINGLE_PAGE"
      ? ["URL", "Mode", "Review"]
      : ["URL", "Mode", "Limits", "Review"];
  const currentStepLabel = websiteStepLabels[websiteStep];
  const isReviewStep = currentStepLabel === "Review";

  const { folders, reload: reloadFolders } = useKnowledgeFolders();
  const [newFolderName, setNewFolderName] = useState("");
  const [isCreatingFolder, setIsCreatingFolder] = useState(false);
  const folderTreeData = buildFolderTreeData(folders);

  const handleCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) return;
    setIsCreatingFolder(true);
    try {
      const parentId = form.getFieldValue("folderId") ?? null;
      const created = await knowledgeFolderService.createFolder({
        parentId,
        name,
      });
      await reloadFolders();
      form.setFieldValue("folderId", created.id);
      setNewFolderName("");
      toast.success(`Folder "${created.name}" created`);
    } catch (err) {
      toast.error(
        err instanceof ApiError ? err.message : "Failed to create folder",
      );
    } finally {
      setIsCreatingFolder(false);
    }
  };

  const hasPendingUploads = items.some(
    (it) => it.status === "uploading" || it.status === "queued",
  );
  const doneItems = items.filter((it) => it.status === "done" && it.url);
  const pdfSubmitDisabled =
    connectorKind === "PDF_UPLOAD" &&
    (hasPendingUploads || doneItems.length === 0);
  const atFileLimit = items.length >= MAX_FILES;
  const totalBytes = items.reduce((sum, it) => sum + it.file.size, 0);

  const handlePickFiles = (file: File) => {
    const rejected = addFiles([file]);
    for (const r of rejected) {
      toast.error(`${r.file.name}: ${r.reason}`);
    }
    return false;
  };

  interface CreateAndSyncResult {
    outcome: "syncStarted" | "syncFailed" | "createFailed";
    sourceId?: string;
    runId?: string;
    error?: string;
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
    },
  ): Promise<CreateAndSyncResult> => {
    let created;
    try {
      created = await knowledgeSourceService.createSource({ ...payload, name });
    } catch (error) {
      return {
        outcome: "createFailed",
        error:
          error instanceof ApiError
            ? error.message
            : `Could not create source \"${name}\"`,
      };
    }
    try {
      const { runId } = await knowledgeSourceService.syncSource(created.id);
      return { outcome: "syncStarted", sourceId: created.id, runId };
    } catch {
      return { outcome: "syncFailed", sourceId: created.id };
    }
  };

  const reportBatchResult = (
    syncStarted: number,
    syncFailed: number,
    createFailed: number,
  ) => {
    if (syncFailed === 0 && createFailed === 0) {
      toast.success(
        `${syncStarted} source(s) created. Content checks started in the background.`,
      );
      return;
    }
    const parts = [`${syncStarted} checks started`];
    if (syncFailed > 0)
      parts.push(`${syncFailed} created but could not start checking`);
    if (createFailed > 0) parts.push(`${createFailed} failed to create`);
    if (syncStarted === 0 && createFailed > 0 && syncFailed === 0) {
      toast.error(parts.join(", "));
    } else {
      toast.warning(
        `${parts.join(", ")} — retry the content check from Manage sources if needed`,
      );
    }
  };

  const submitPdfSources = async (values: FormValues) => {
    setIsSubmitting(true);
    let syncStarted = 0;
    let syncFailed = 0;
    let createFailed = 0;
    const createErrors: string[] = [];
    const startedRuns: Array<{ sourceId: string; runId: string }> = [];

    const CREATE_CONCURRENCY = 3;
    let cursor = 0;
    const worker = async () => {
      while (cursor < doneItems.length) {
        const item = doneItems[cursor];
        cursor += 1;
        const name = item.file.name.replace(/\.pdf$/i, "");
        const result = await createAndSyncOne(name, {
          connectorKind: "PDF_UPLOAD",
          config: JSON.stringify({
            fileUrl: item.url,
            storageKey: item.storageKey,
            sizeBytes: item.file.size,
          }),
          contentType: values.contentType,
          folderId: values.folderId ?? null,
          autoPublish: values.autoPublish,
          defaultFinEnabled: values.defaultFinEnabled,
          defaultCopilotEnabled: values.defaultCopilotEnabled,
        });
        if (result.outcome === "syncStarted") {
          syncStarted += 1;
          if (result.sourceId && result.runId) {
            startedRuns.push({
              sourceId: result.sourceId,
              runId: result.runId,
            });
          }
        } else if (result.outcome === "syncFailed") syncFailed += 1;
        else {
          createFailed += 1;
          if (result.error) createErrors.push(result.error);
        }
      }
    };
    await Promise.all(
      Array.from(
        { length: Math.min(CREATE_CONCURRENCY, doneItems.length) },
        worker,
      ),
    );
    setIsSubmitting(false);

    if (syncStarted === 0 && syncFailed === 0 && createFailed > 0) {
      toast.error(
        createErrors[0] ?? `Failed to create ${createFailed} source(s)`,
      );
      return;
    }
    if (createErrors.length > 0) {
      toast.error(createErrors[0]);
    }
    reportBatchResult(syncStarted, syncFailed, createFailed);
    onCreated(undefined, undefined, startedRuns);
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
      toast.error(result.error ?? "Failed to create source");
      return;
    }
    if (result.outcome === "syncFailed") {
      toast.warning(
        "Source created, but the first sync failed — retry from Manage sources",
      );
    } else {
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
      toast.error(result.error ?? "Failed to create source");
      return;
    }
    if (result.outcome === "syncFailed") {
      toast.warning(
        "Source created, but the first sync failed — retry from Manage sources",
      );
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
    } catch {}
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
        style:
          connectorKind === "WEBSITE_CRAWL" && websiteStep > 0
            ? { marginRight: "auto" }
            : undefined,
      }}
      okText={
        connectorKind === "PDF_UPLOAD"
          ? `Create ${doneItems.length || ""} source(s)`.trim()
          : connectorKind === "WEBSITE_CRAWL"
            ? isReviewStep
              ? "Create"
              : "Next"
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
          folderId: initialFolderId ?? undefined,
          contentType: "PUBLIC_ARTICLE",
          mode: "SINGLE_PAGE",
          maxPages: 50,
          maxDepth: 3,
          pruneMissing: false,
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
              Source type:{" "}
              <span className="font-medium text-white">
                {CONNECTOR_LABELS[connectorKind]}
              </span>
            </div>
            <Form.Item name="connectorKind" hidden>
              <Input />
            </Form.Item>
          </>
        ) : (
          <Form.Item
            name="connectorKind"
            label="Source type"
            rules={[{ required: true }]}
          >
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

            {}
            <div className={currentStepLabel === "URL" ? "" : "hidden"}>
              <Form.Item
                name="name"
                label="Name"
                rules={[
                  { required: true, whitespace: true, message: "Enter a name" },
                ]}
              >
                <Input placeholder="e.g. Product handbook" maxLength={150} />
              </Form.Item>
              <Form.Item
                name="url"
                label="URL"
                rules={[
                  { required: true, type: "url", message: "Enter a valid URL" },
                ]}
              >
                <Input placeholder="https://example.com/docs/" />
              </Form.Item>
            </div>

            {}
            <div className={currentStepLabel === "Mode" ? "" : "hidden"}>
              <Form.Item
                name="mode"
                label="Crawl mode"
                rules={[{ required: true }]}
              >
                <Select
                  onChange={(v: CrawlMode) => setCrawlMode(v)}
                  options={CRAWL_MODE_OPTIONS.map((o) => ({
                    value: o.value,
                    label: o.label,
                  }))}
                />
              </Form.Item>
              <div className="rounded-lg border border-white/8 bg-white/[0.03] px-3 py-2.5 text-xs text-slate-400">
                {
                  CRAWL_MODE_OPTIONS.find((o) => o.value === crawlMode)
                    ?.description
                }
              </div>
            </div>

            {}
            {crawlMode !== "SINGLE_PAGE" && (
              <div className={currentStepLabel === "Limits" ? "" : "hidden"}>
                <div className="grid grid-cols-2 gap-3">
                  <Form.Item
                    name="maxPages"
                    label="Max pages"
                    rules={[
                      {
                        required: true,
                        type: "number",
                        min: 1,
                        max: MAX_ALLOWED_PAGES,
                      },
                    ]}
                  >
                    <InputNumber
                      className="!w-full"
                      min={1}
                      max={MAX_ALLOWED_PAGES}
                      precision={0}
                    />
                  </Form.Item>
                  {crawlMode === "CRAWL" && (
                    <Form.Item
                      name="maxDepth"
                      label="Max depth"
                      rules={[
                        {
                          required: true,
                          type: "number",
                          min: 0,
                          max: MAX_ALLOWED_DEPTH,
                        },
                      ]}
                    >
                      <InputNumber
                        className="!w-full"
                        min={0}
                        max={MAX_ALLOWED_DEPTH}
                        precision={0}
                      />
                    </Form.Item>
                  )}
                </div>
                <div className="-mt-2 mb-4 text-xs text-slate-500">
                  Hard limit: up to {MAX_ALLOWED_PAGES} pages
                  {crawlMode === "CRAWL"
                    ? `, max depth ${MAX_ALLOWED_DEPTH}`
                    : ""}
                  .
                </div>

                <Form.Item
                  name="includePatterns"
                  label="Only crawl URLs containing (optional)"
                >
                  <Select
                    mode="tags"
                    open={false}
                    placeholder="e.g. /docs/ — press Enter to add"
                    tokenSeparators={[","]}
                  />
                </Form.Item>
                <Form.Item
                  name="excludePatterns"
                  label="Skip URLs containing (optional)"
                >
                  <Select
                    mode="tags"
                    open={false}
                    placeholder="e.g. /blog/ — press Enter to add"
                    tokenSeparators={[","]}
                  />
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
                {atFileLimit
                  ? `Maximum ${MAX_FILES} files reached`
                  : "Click or drag PDF files to this area"}
              </p>
              <p className="text-xs text-slate-500">
                Each file becomes its own source, named after the file — up to{" "}
                {MAX_FILES} files, {MAX_FILE_SIZE_LABEL} each.
              </p>
            </Dragger>
            <p className="mt-2 text-xs leading-relaxed text-slate-400">
              Choose a PDF with selectable text when possible. For scans or
              tables, turn off automatic publishing and review the extracted
              content against the original before using it in Fin or Copilot.
            </p>

            {items.length > 0 && (
              <div className="mt-3">
                <div className="mb-2 flex items-center justify-between text-xs text-slate-500">
                  <span>
                    {items.length}/{MAX_FILES} files · {formatBytes(totalBytes)}
                  </span>
                  <button
                    type="button"
                    className="text-slate-400 hover:text-white"
                    onClick={reset}
                  >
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
            <Form.Item
              name="name"
              label="Name"
              rules={[
                { required: true, whitespace: true, message: "Enter a name" },
              ]}
            >
              <Input placeholder="e.g. Docs repo" maxLength={150} />
            </Form.Item>
            <div className="grid grid-cols-2 gap-3">
              <Form.Item
                name="owner"
                label="Owner"
                rules={[
                  {
                    required: true,
                    whitespace: true,
                    message: "Enter the repo owner",
                  },
                ]}
              >
                <Input placeholder="octocat" />
              </Form.Item>
              <Form.Item
                name="repo"
                label="Repository"
                rules={[
                  {
                    required: true,
                    whitespace: true,
                    message: "Enter the repo name",
                  },
                ]}
              >
                <Input placeholder="hello-world" />
              </Form.Item>
            </div>
            <Form.Item
              name="branch"
              label="Branch"
              rules={[
                { required: true, whitespace: true, message: "Enter a branch" },
              ]}
            >
              <Input placeholder="main" />
            </Form.Item>
            <div className="mb-4 rounded-lg border border-white/8 bg-white/[0.03] px-3 py-2.5 text-xs text-slate-400">
              Public repositories only. Syncs Markdown files (.md, .mdx by
              default) and skips unchanged files automatically.
            </div>

            <Form.Item
              name="includePatterns"
              label="Only sync paths containing (optional)"
            >
              <Select
                mode="tags"
                open={false}
                placeholder="e.g. .md — press Enter to add"
                tokenSeparators={[","]}
              />
            </Form.Item>
            <Form.Item
              name="excludePatterns"
              label="Skip paths containing (optional)"
            >
              <Select
                mode="tags"
                open={false}
                placeholder="e.g. /vendor/ — press Enter to add"
                tokenSeparators={[","]}
              />
            </Form.Item>
            <Form.Item name="pruneMissing" valuePropName="checked">
              <Checkbox>
                Archive articles for files no longer found in the repo on future
                syncs
              </Checkbox>
            </Form.Item>

            <Form.Item
              name="maxFiles"
              label="Max files per sync (optional)"
              rules={[
                { type: "number", min: 1, max: MAX_ALLOWED_GITHUB_FILES },
              ]}
            >
              <InputNumber
                className="!w-full"
                min={1}
                max={MAX_ALLOWED_GITHUB_FILES}
                precision={0}
                placeholder={`Up to ${MAX_ALLOWED_GITHUB_FILES}`}
              />
            </Form.Item>
          </>
        )}

        {}
        <div
          className={
            connectorKind === "WEBSITE_CRAWL" && !isReviewStep ? "hidden" : ""
          }
        >
          {connectorKind === "WEBSITE_CRAWL" && (
            <Form.Item shouldUpdate className="mb-4">
              {() => {
                const values = form.getFieldsValue();
                const config = buildWebsiteConfig(values as FormValues);
                return (
                  <div className="rounded-lg border border-white/8 bg-white/[0.03] px-3 py-2.5 text-xs text-slate-300">
                    <div className="mb-1 font-medium text-slate-200">
                      {values.name}
                    </div>
                    <div className="truncate text-slate-400">{config.url}</div>
                    <div className="mt-1.5 flex flex-wrap gap-x-3 gap-y-1 text-slate-500">
                      <span>Mode: {config.mode ?? "SINGLE_PAGE"}</span>
                      {config.maxPages != null && (
                        <span>Max {config.maxPages} pages</span>
                      )}
                      {config.maxDepth != null && (
                        <span>Depth {config.maxDepth}</span>
                      )}
                      {config.pruneMissing && (
                        <span>Auto-archive missing pages</span>
                      )}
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
                    <div className="px-2 py-3 text-center text-xs text-slate-500">
                      No folders yet — create one below
                    </div>
                  )}
                  <Divider style={{ margin: "8px 0" }} />
                  <div
                    className="flex gap-2 px-2 pb-2"
                    onKeyDown={(e) => e.stopPropagation()}
                  >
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
            {connectorKind === "PDF_UPLOAD"
              ? "Applies to every file created in this batch."
              : "Applies to this source."}
          </div>

          <Form.Item
            name="contentType"
            label="Creates content of type"
            rules={[{ required: true }]}
          >
            <Select
              options={[
                { value: "PUBLIC_ARTICLE", label: "Public article" },
                { value: "INTERNAL_ARTICLE", label: "Internal article" },
                { value: "SNIPPET", label: "Snippet" },
              ]}
            />
          </Form.Item>

          {}
          <Form.Item
            name="autoPublish"
            valuePropName="checked"
            className="mb-1"
          >
            <Checkbox>Automatically publish content from this source</Checkbox>
          </Form.Item>
          <div className="-mt-1 mb-4 rounded-lg border border-amber-400/20 bg-amber-400/[0.06] px-3 py-2.5 text-xs text-amber-200/90">
            Content from this source will be published and used to respond to
            customers without manual approval.
          </div>
          {connectorKind === "WEBSITE_CRAWL" && (
            <div className="-mt-2 mb-4 rounded-lg border border-slate-700/60 bg-slate-800/30 px-3 py-2.5 text-xs leading-5 text-slate-300">
              Every page is checked before it is added. Sign-in screens, bot
              checks and pages with almost no text are skipped. Pages that look
              incomplete, such as very short pages or link lists, are kept as
              drafts for you to review, even when automatic publishing is on.
            </div>
          )}

          <Form.Item
            shouldUpdate={(prev, cur) => prev.autoPublish !== cur.autoPublish}
            className="mb-0"
          >
            {() =>
              form.getFieldValue("autoPublish") ? (
                <div className="mb-4 flex flex-col gap-1 pl-1">
                  <Form.Item
                    name="defaultFinEnabled"
                    valuePropName="checked"
                    className="mb-0"
                  >
                    <Checkbox>Enable for Fin (AI agent)</Checkbox>
                  </Form.Item>
                  <Form.Item
                    name="defaultCopilotEnabled"
                    valuePropName="checked"
                    className="mb-0"
                  >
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
