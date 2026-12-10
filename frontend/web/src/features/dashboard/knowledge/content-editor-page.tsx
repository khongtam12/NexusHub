"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import dynamic from "next/dynamic";
import { getCommands } from "@uiw/react-md-editor/commands";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { App, Button, Input, Segmented, Skeleton, Spin, Tabs, Tag, Tooltip } from "antd";
import {
  ArrowLeftOutlined,
  CheckOutlined,
  CopyOutlined,
  DeleteOutlined,
  FilePdfOutlined,
  InboxOutlined,
  InfoCircleOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import {
  knowledgeContentService,
  type ContentResponse,
  type UpdateContentRequest,
} from "@/services/knowledge-content.service";
import { createVideoMarkdownComponents } from "@/components/knowledge/video-embed-block";
import { PrivateArticleVideo } from "./components/private-article-video";
import { rehypeExtractVideoFence } from "@/lib/rehype-video-fence";
import { ContentMetadataPanel } from "./components/content-metadata-panel";
import { KnowledgeAuthorityField } from "./components/knowledge-authority-field";
import { ContentTagsPanel } from "./components/content-tags-panel";
import { ContentTranslationsPanel } from "./components/content-translations-panel";
import { KNOWLEDGE_LOCALE_UI_ENABLED } from "./constants/locales";
import { ContentVersionsPanel } from "./components/content-versions-panel";
import { PdfOriginalPreview } from "./components/pdf-original-preview";
import { FaqDraftDialog } from "./components/faq-draft-dialog";
import { MarkdownTableDialog } from "./components/markdown-table-dialog";
import {
  applyTable,
  locateTable,
  type TableTarget,
} from "./lib/markdown-table";
import { createSignedMarkdownImageRenderer } from "@/components/knowledge/signed-markdown-images";
import {
  createAttachmentCommand,
  createImageCommand,
  createVideoUploadCommand,
  videoLinkCommand,
} from "./components/editor-commands";
import {
  PendingUploadRegistry,
  type UploadProgress,
} from "./lib/pending-uploads";
import { appendFaqPairs, hasOpenFaqFence } from "./lib/faq-draft";
import { QUALITY_REASONS } from "./lib/crawl-quality";
import {
  getKnowledgeReturnLabel,
  getSafeDashboardReturnPath,
} from "@/lib/knowledge-navigation";
import { parseKnowledgeAttachmentReference } from "@/lib/knowledge-attachment-reference";
import type { ComponentPropsWithoutRef } from "react";

function EditorAttachmentLink({
  href,
  children,
}: ComponentPropsWithoutRef<"a">) {
  const attachment = parseKnowledgeAttachmentReference(href);
  const [loading, setLoading] = useState(false);
  if (!attachment) return <a href={href}>{children}</a>;
  return (
    <button
      type="button"
      className="cursor-pointer text-blue-400 hover:underline disabled:opacity-60"
      disabled={loading}
      onClick={async () => {
        setLoading(true);
        try {
          const url = await knowledgeContentService.getAttachmentDownloadUrl(
            attachment.contentId,
            attachment.assetId,
          );
          const link = document.createElement("a");
          link.href = url;
          link.referrerPolicy = "no-referrer";
          link.download = "";
          document.body.append(link);
          link.click();
          link.remove();
        } catch {
          toast.error("Couldn't load the attachment.");
        } finally {
          setLoading(false);
        }
      }}
    >
      {children}
    </button>
  );
}

const MDEditor = dynamic(() => import("@uiw/react-md-editor"), { ssr: false });

const STATUS_COLORS: Record<string, string> = {
  DRAFT: "default",
  PUBLISHED: "green",
  ARCHIVED: "red",
};

function EditorFields({
  title,
  body,
  editable,
  onTitleChange,
  onBodyChange,
  uploadRegistry,
  contentId,
  isFaq,
  locale,
}: {
  title: string;
  body: string;
  editable: boolean;
  onTitleChange: (value: string) => void;
  onBodyChange: (value: string) => void;
  uploadRegistry: PendingUploadRegistry;
  contentId: string;
  isFaq: boolean;
  locale: string;
}) {
  const [mode, setMode] = useState<"edit" | "preview">("edit");
  const [faqDialogOpen, setFaqDialogOpen] = useState(false);
  const [tableTarget, setTableTarget] = useState<TableTarget | null>(null);
  const [tableDialogOpen, setTableDialogOpen] = useState(false);
  const editorRef = useRef<HTMLDivElement>(null);
  const restoreSelection = useRef<TableTarget["selection"] | null>(null);
  const editorCommands = useMemo(
    () => [
      ...getCommands().map((command) =>
        command.name !== "table"
          ? command
          : {
              ...command,
              buttonProps: {
                ...command.buttonProps,
                title: "Add or edit table",
                "aria-label": "Add or edit table",
              },
              execute: ({
                text,
                selection,
              }: Parameters<NonNullable<typeof command.execute>>[0]) => {
                const target = locateTable(text, selection);
                if (!target) {
                  toast.error(
                    "Move the cursor outside the code block to insert a table.",
                  );
                  return;
                }
                restoreSelection.current = selection;
                setTableTarget(target);
                setTableDialogOpen(true);
              },
            },
      ),
      createAttachmentCommand(uploadRegistry),
      createImageCommand(uploadRegistry),
      createVideoUploadCommand(uploadRegistry),
      videoLinkCommand,
    ],
    [uploadRegistry],
  );
  const components = useMemo(
    () => ({
      ...createVideoMarkdownComponents((assetId) => (
        <PrivateArticleVideo
          key={assetId}
          contentId={contentId}
          assetId={assetId}
        />
      )),
      a: EditorAttachmentLink,
      img: createSignedMarkdownImageRenderer((ids) =>
        knowledgeContentService.getPreviewImageUrls(contentId, ids),
      ),
    }),
    [contentId],
  );

  return (
    <>
      <div className="mb-4 flex shrink-0 items-center gap-3">
        <Input
          className="min-w-0 flex-1 text-lg font-semibold"
          size="large"
          placeholder="Title"
          value={title}
          disabled={!editable}
          onChange={(e) => onTitleChange(e.target.value)}
        />
        <Segmented
          value={mode}
          onChange={(value) => setMode(value as "edit" | "preview")}
          options={[
            { label: "Write", value: "edit" },
            { label: "Preview", value: "preview" },
          ]}
        />
      </div>
      {isFaq && editable && mode === "edit" && (
        <div className="mb-3 flex shrink-0 flex-wrap items-center justify-between gap-x-4 gap-y-2 rounded-lg border border-orange-500/20 border-l-2 border-l-orange-400 bg-orange-500/[0.04] px-3.5 py-2.5">
          <p className="max-w-prose text-xs text-slate-300">
            Keep each question with its answer so Fin AI and Copilot can find
            the right information.
          </p>
          <Button
            size="small"
            className="!border-orange-500/40 !bg-orange-500/15 !text-orange-300 hover:!bg-orange-500/25 hover:!text-orange-200 !font-medium"
            onClick={() => {
              if (hasOpenFaqFence(body)) {
                toast.error(
                  "Close the open code block before adding FAQ pairs.",
                );
                return;
              }
              setFaqDialogOpen(true);
            }}
          >
            + Write FAQ pairs
          </Button>
        </div>
      )}
      {isFaq && editable && faqDialogOpen && (
        <FaqDraftDialog
          onClose={() => setFaqDialogOpen(false)}
          onInsert={(pairs) => {
            if (hasOpenFaqFence(body)) {
              toast.error("Close the open code block before adding FAQ pairs.");
              return;
            }
            onBodyChange(appendFaqPairs(body, pairs, locale));
            setFaqDialogOpen(false);
          }}
        />
      )}
      {tableTarget && (
        <MarkdownTableDialog
          initial={tableTarget.table}
          open={tableDialogOpen && editable && mode === "edit"}
          onClose={() => setTableDialogOpen(false)}
          afterClose={() => {
            const editor =
              editorRef.current?.querySelector<HTMLTextAreaElement>("textarea");
            const selection = restoreSelection.current;
            if (editor && !editor.disabled && mode === "edit" && selection) {
              editor.focus();
              editor.setSelectionRange(selection.start, selection.end);
            }
            restoreSelection.current = null;
            setTableTarget(null);
            setTableDialogOpen(false);
          }}
          onApply={(table) => {
            if (
              !editable ||
              mode !== "edit" ||
              body.replace(/\r\n?/gu, "\n") !== tableTarget.source
            ) {
              toast.error(
                "The article changed. Reopen the table editor to try again.",
              );
              setTableDialogOpen(false);
              return;
            }
            const next = applyTable(tableTarget, table);
            restoreSelection.current = { start: next.caret, end: next.caret };
            onBodyChange(next.body);
            setTableDialogOpen(false);
          }}
        />
      )}
      <div ref={editorRef} className="min-h-0 flex-1" data-color-mode="dark">
        <MDEditor
          value={body}
          onChange={(v) => onBodyChange(v || "")}
          height="100%"
          preview={mode}
          previewOptions={{
            rehypePlugins: [rehypeExtractVideoFence],
            components,
          }}
          commands={editorCommands}
          hideToolbar={!editable || mode === "preview"}
          textareaProps={{ disabled: !editable }}
        />
      </div>
    </>
  );
}

export function ContentEditorPage() {
  const workspaceId = useActiveWorkspace();
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const searchParams = useSearchParams();
  const { hasPermission } = usePermissions();
  const { modal } = App.useApp();
  const canDraft = hasPermission("knowledge:draft_articles");
  const canPublish = hasPermission("knowledge:publish_articles");
  const canDelete = hasPermission("knowledge:delete_content");

  const [content, setContent] = useState<ContentResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [isSaving, setIsSaving] = useState(false);
  const [isTransitioning, setIsTransitioning] = useState(false);
  const [isUpdatingAuthority, setIsUpdatingAuthority] = useState(false);
  const [schedulePending, setSchedulePending] = useState({
    from: false,
    to: false,
  });
  const hasPendingSchedule = schedulePending.from || schedulePending.to;
  const [pdfViewTab, setPdfViewTab] = useState<"original" | "extracted">(
    "original",
  );
  const [uploadRegistry] = useState(() => new PendingUploadRegistry());
  const [uploadProgress, setUploadProgress] = useState<UploadProgress | null>(
    null,
  );

  const load = useCallback(async () => {
    setIsLoading(true);
    uploadRegistry.clear();
    setSchedulePending({ from: false, to: false });
    try {
      const data = await knowledgeContentService.getContent(params.id);
      setContent(data);
      setTitle(data.title);
      setBody(data.body);
      setPdfViewTab("original");
    } catch {
      toast.error("Content not found");
      router.push("/dashboard/knowledge/contents");
    } finally {
      setIsLoading(false);
    }
  }, [params.id, router, uploadRegistry]);

  useEffect(() => {
    // Route changes are the external event that refreshes the editor state.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    load();
  }, [load]);

  useEffect(() => {
    if (!content) return;
    const dirty = title !== content.title || body !== content.body;
    if (!dirty) return;
    const handler = (e: BeforeUnloadEvent) => {
      e.preventDefault();
      e.returnValue = "";
    };
    window.addEventListener("beforeunload", handler);
    return () => window.removeEventListener("beforeunload", handler);
  }, [content, title, body]);

  if (isLoading || !content) {
    return (
      <div className="p-6">
        <Skeleton active />
      </div>
    );
  }

  const isArchived = content.status === "ARCHIVED";
  const qualityReason = content.qualityFlag
    ? QUALITY_REASONS[content.qualityFlag]
    : null;
  const editableFields = canDraft && !isArchived;
  const isDirty = title !== content.title || body !== content.body;
  const isPdfImport =
    content.source === "IMPORT" && content.connectorKind === "PDF_UPLOAD";
  const returnTo = getSafeDashboardReturnPath(searchParams.get("returnTo"));
  const backDestination = returnTo ?? "/dashboard/knowledge/contents";
  const backLabel = returnTo
    ? getKnowledgeReturnLabel(searchParams.get("returnContext"))
    : "Back to knowledge";

  const patch = async (
    update: UpdateContentRequest,
    successMessage?: string,
  ) => {
    try {
      const updated = await knowledgeContentService.updateContent(
        content.id,
        update,
      );
      setContent(updated);
      if (successMessage) toast.success(successMessage);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Update failed");
    }
  };

  const resolvePendingUploads = async (
    currentBody: string,
  ): Promise<string | null> => {
    try {
      const { body: resolvedBody, failed } = await uploadRegistry.resolve(
        currentBody,
        content.id,
        setUploadProgress,
      );
      if (resolvedBody !== currentBody) setBody(resolvedBody);
      if (failed.length > 0) {
        toast.error(`Upload failed: ${failed.join(", ")}. Try saving again.`);
        return null;
      }
      return resolvedBody;
    } finally {
      setUploadProgress(null);
    }
  };

  const saveDraft = async () => {
    setIsSaving(true);
    try {
      const resolvedBody = await resolvePendingUploads(body);
      if (resolvedBody === null) return;
      const updated = await knowledgeContentService.updateContent(content.id, {
        title,
        body: resolvedBody,
      });
      setContent(updated);
      toast.success("Draft saved");
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Save failed");
    } finally {
      setIsSaving(false);
    }
  };

  const publish = async () => {
    modal.confirm({
      title: "Publish this content?",
      content:
        "This creates a version snapshot and, if “Use for Fin AI” is on, syncs it into the AI index.",
      okText: "Publish",
      onOk: async () => {
        setIsTransitioning(true);
        try {
          const resolvedBody = await resolvePendingUploads(body);
          if (resolvedBody === null) return;
          const edits =
            title !== content.title || resolvedBody !== content.body
              ? { title, body: resolvedBody }
              : undefined;
          const updated = await knowledgeContentService.publishContent(
            content.id,
            edits,
          );
          setContent(updated);
          toast.success("Published");
        } catch (err) {
          toast.error(err instanceof ApiError ? err.message : "Publish failed");
        } finally {
          setIsTransitioning(false);
        }
      },
    });
  };

  const goBack = () => {
    if (!isDirty && !hasPendingSchedule) {
      router.push(backDestination);
      return;
    }
    modal.confirm({
      title: "Discard unsaved changes?",
      content:
        "You have unsaved edits (including any newly picked images/videos) that will be lost.",
      okText: "Discard",
      okButtonProps: { danger: true },
      onOk: () => router.push(backDestination),
    });
  };

  const archive = async () => {
    modal.confirm({
      title: "Archive this content?",
      content: "It will stop being used by Fin AI and can no longer be edited.",
      okText: "Archive",
      okButtonProps: { danger: true },
      onOk: async () => {
        setIsTransitioning(true);
        try {
          const updated = await knowledgeContentService.archiveContent(
            content.id,
          );
          setContent(updated);
          toast.success("Archived");
        } catch (err) {
          toast.error(err instanceof ApiError ? err.message : "Archive failed");
        } finally {
          setIsTransitioning(false);
        }
      },
    });
  };

  const remove = () => {
    const imported = content.source === "IMPORT" && !!content.sourceId;
    modal.confirm({
      title: "Delete this content permanently?",
      content: imported
        ? "Its version history is deleted too and it is removed from Fin AI. This article comes from a source, so the next sync will import it again — archive it instead if you want to keep it out."
        : "Its version history is deleted too and it is removed from Fin AI. This can't be undone.",
      okText: "Delete",
      okButtonProps: { danger: true },
      onOk: async () => {
        setIsTransitioning(true);
        try {
          await knowledgeContentService.deleteContent(content.id);
          toast.success("Deleted");
          router.push(backDestination);
        } catch (err) {
          toast.error(err instanceof ApiError ? err.message : "Delete failed");
          setIsTransitioning(false);
        }
      },
    });
  };

  const pdfHeading = (
    <div className="flex items-center justify-between gap-2">
      <div className="flex min-w-0 items-center gap-2 text-lg font-semibold text-white">
        <FilePdfOutlined className="text-red-400/80" />
        <span className="truncate">{content.title}</span>
      </div>
      <div className="flex shrink-0 items-center gap-2">
        <Tooltip
          placement="bottomRight"
          title={
            pdfViewTab === "original"
              ? "Compare the original PDF with the extracted content before using this article in Fin or Copilot."
              : editableFields
                ? "Fin and Copilot index the published text when enabled. Check tables and scanned pages against the original. You can edit the text here without uploading the PDF again."
                : "Fin and Copilot index this text when the article is published and enabled for them. Use the original PDF to verify it."
          }
        >
          <InfoCircleOutlined className="cursor-help text-slate-400 hover:text-slate-200" aria-label="About this view" />
        </Tooltip>
        <Segmented
          value={pdfViewTab}
          onChange={(value) => setPdfViewTab(value as "original" | "extracted")}
          options={[
            { label: "Original PDF", value: "original" },
            { label: "Extracted content", value: "extracted" },
          ]}
        />
      </div>
    </div>
  );

  return (
    <div className="flex h-full w-full flex-col">
      <div className="flex items-center justify-between border-b border-white/8 px-6 py-3">
        <div className="flex items-center gap-3">
          <Button
            type="text"
            icon={<ArrowLeftOutlined />}
            onClick={goBack}
            aria-label={backLabel}
          >
            <span className="hidden sm:inline">{backLabel}</span>
          </Button>
          <Tag color={STATUS_COLORS[content.status]}>{content.status}</Tag>
          <span className="text-xs text-slate-500">{content.type}</span>
        </div>
        <div className="flex items-center gap-2">
          {uploadProgress && (
            <span className="flex items-center gap-2 text-xs text-sky-300">
              <Spin size="small" />
              <span className="max-w-[22rem] truncate">
                Uploading {uploadProgress.fileName}
                {uploadProgress.total > 1 &&
                  ` (${uploadProgress.index}/${uploadProgress.total})`}{" "}
                — {uploadProgress.percent}%
              </span>
            </span>
          )}
          {isTransitioning && !uploadProgress && <Spin size="small" />}
          {!editableFields &&
            body?.trim() &&
            (!isPdfImport || pdfViewTab === "extracted") && (
              <Button
                icon={<CopyOutlined />}
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText(body.trim());
                    toast.success("Copied content to clipboard.");
                  } catch {
                    toast.error("Could not copy to clipboard.");
                  }
                }}
              >
                Copy content
              </Button>
            )}
          {editableFields && (
            <Button
              onClick={saveDraft}
              loading={isSaving}
              disabled={
                !isDirty ||
                isUpdatingAuthority ||
                isTransitioning ||
                hasPendingSchedule
              }
            >
              Save draft
            </Button>
          )}
          {canPublish && !isArchived && (
            <Button
              type="primary"
              icon={<CheckOutlined />}
              onClick={publish}
              disabled={
                isSaving ||
                isUpdatingAuthority ||
                isTransitioning ||
                hasPendingSchedule ||
                (content.status === "PUBLISHED" && !isDirty)
              }
            >
              {content.status === "PUBLISHED" ? "Republish" : "Publish"}
            </Button>
          )}
          {canPublish && !isArchived && (
            <Button
              icon={<InboxOutlined />}
              onClick={archive}
              disabled={isSaving || isUpdatingAuthority || isTransitioning}
            >
              Archive
            </Button>
          )}
          {canDelete && (
            <Button
              danger
              icon={<DeleteOutlined />}
              onClick={remove}
              disabled={isSaving || isUpdatingAuthority || isTransitioning}
            >
              Delete
            </Button>
          )}
        </div>
      </div>

      <div className="flex flex-1 overflow-hidden">
        <div
          className={`flex h-full min-w-0 flex-1 flex-col p-6 ${isPdfImport && pdfViewTab === "original" ? "overflow-y-auto" : ""}`}
        >
          {editableFields && (
            <div className="mb-4 shrink-0 border-b border-white/8 pb-3">
              <KnowledgeAuthorityField
                value={content.authorityLevel}
                disabled={isSaving || isTransitioning || isUpdatingAuthority}
                onChange={async (authorityLevel) => {
                  setIsUpdatingAuthority(true);
                  try {
                    await patch({ authorityLevel });
                  } finally {
                    setIsUpdatingAuthority(false);
                  }
                }}
              />
            </div>
          )}
          {qualityReason && !isArchived && (
            <div
              role="status"
              className="mb-3 shrink-0 rounded-lg border border-amber-500/20 border-l-2 border-l-amber-400 bg-amber-500/[0.05] px-3.5 py-2.5 text-sm"
            >
              <p className="font-medium text-amber-200">
                Check this page before publishing:{" "}
                {qualityReason.label.toLowerCase()}
              </p>
              <p className="mt-1 max-w-prose text-slate-300">
                {qualityReason.description} It stays out of Fin and Copilot
                until it is published.
                {canPublish &&
                  " Publish it if the content is useful, or archive it to keep it out."}
              </p>
              {content.externalRef &&
                /^https?:\/\//i.test(content.externalRef) && (
                  <a
                    href={content.externalRef}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="mt-1.5 inline-block text-xs text-sky-300 hover:text-sky-200"
                  >
                    Open the original page
                  </a>
                )}
            </div>
          )}
          {isPdfImport ? (
            <>
              {pdfViewTab === "original" ? (
                <div className="flex h-[calc(100vh-140px)] min-h-[600px] shrink-0 flex-col">
                  <PdfOriginalPreview
                    key={content.id}
                    contentId={content.id}
                    title={content.title}
                    heading={pdfHeading}
                    onShowExtracted={() => setPdfViewTab("extracted")}
                  />
                </div>
              ) : (
                <>
                  <div className="mb-3 shrink-0">{pdfHeading}</div>
                  <EditorFields
                    key={`${workspaceId}:${content.id}`}
                    contentId={content.id}
                    title={title}
                    body={body}
                    editable={editableFields && !isSaving && !isTransitioning}
                    isFaq={content.authorityLevel === "FAQ"}
                    locale={content.locale}
                    onTitleChange={setTitle}
                    onBodyChange={setBody}
                    uploadRegistry={uploadRegistry}
                  />
                </>
              )}
            </>
          ) : (
            <EditorFields
              key={`${workspaceId}:${content.id}`}
              contentId={content.id}
              title={title}
              body={body}
              editable={editableFields && !isSaving && !isTransitioning}
              isFaq={content.authorityLevel === "FAQ"}
              locale={content.locale}
              onTitleChange={setTitle}
              onBodyChange={setBody}
              uploadRegistry={uploadRegistry}
            />
          )}
        </div>

        {(editableFields || canPublish || canDelete) && (
          <div className="w-80 shrink-0 overflow-y-auto border-l border-white/8 p-4">
            <Tabs
              items={[
                {
                  key: "metadata",
                  label: "Metadata",
                  children: (
                    <ContentMetadataPanel
                      content={content}
                      disabled={!editableFields || isSaving || isTransitioning}
                      onChange={(update) => patch(update)}
                      onSchedulePendingChange={(field, pending) => {
                        setSchedulePending((current) => ({
                          ...current,
                          [field]: pending,
                        }));
                      }}
                    />
                  ),
                },
                {
                  key: "tags",
                  label: "Tags",
                  children: (
                    <ContentTagsPanel
                      contentId={content.id}
                      disabled={!editableFields}
                    />
                  ),
                },
                ...(KNOWLEDGE_LOCALE_UI_ENABLED
                  ? [
                      {
                        key: "translations",
                        label: "Translations",
                        children: (
                          <ContentTranslationsPanel
                            content={content}
                            disabled={!editableFields}
                          />
                        ),
                      },
                    ]
                  : []),
                {
                  key: "versions",
                  label: "History",
                  children: (
                    <ContentVersionsPanel
                      contentId={content.id}
                      onRestored={load}
                      refreshKey={content.updatedAt}
                      canRestore={canPublish && !isArchived}
                    />
                  ),
                },
              ]}
            />
          </div>
        )}
      </div>
    </div>
  );
}
