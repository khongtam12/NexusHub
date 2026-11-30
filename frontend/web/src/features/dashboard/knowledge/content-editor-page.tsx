"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import dynamic from "next/dynamic";
import { getCommands } from "@uiw/react-md-editor/commands";
import { useParams, useRouter, useSearchParams } from "next/navigation";
import { App, Button, Input, Segmented, Skeleton, Spin, Tabs, Tag } from "antd";
import { ArrowLeftOutlined, CheckOutlined, DeleteOutlined, FilePdfOutlined, InboxOutlined } from "@ant-design/icons";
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
import { ContentTagsPanel } from "./components/content-tags-panel";
import { ContentTranslationsPanel } from "./components/content-translations-panel";
import { ContentVersionsPanel } from "./components/content-versions-panel";
import { PdfOriginalPreview } from "./components/pdf-original-preview";
import { createSignedMarkdownImageRenderer } from "@/components/knowledge/signed-markdown-images";
import { createAttachmentCommand, createImageCommand, createVideoUploadCommand, videoLinkCommand } from "./components/editor-commands";
import { PendingUploadRegistry, type UploadProgress } from "./lib/pending-uploads";
import { getKnowledgeReturnLabel, getSafeDashboardReturnPath } from "@/lib/knowledge-navigation";
import { parseKnowledgeAttachmentReference } from "@/lib/knowledge-attachment-reference";
import type { ComponentPropsWithoutRef } from "react";

function EditorAttachmentLink({ href, children }: ComponentPropsWithoutRef<"a">) {
  const attachment = parseKnowledgeAttachmentReference(href);
  const [loading, setLoading] = useState(false);
  if (!attachment) return <a href={href}>{children}</a>;
  return (
    <button type="button" className="cursor-pointer text-blue-400 hover:underline disabled:opacity-60"
      disabled={loading} onClick={async () => {
        setLoading(true);
        try {
          const url = await knowledgeContentService.getAttachmentDownloadUrl(attachment.contentId, attachment.assetId);
          const link = document.createElement("a");
          link.href = url;
          link.referrerPolicy = "no-referrer";
          link.download = "";
          document.body.append(link);
          link.click();
          link.remove();
        } catch {
          toast.error("Không tải được tệp đính kèm.");
        } finally {
          setLoading(false);
        }
      }}>
      {children}
    </button>
  );
}

const MDEditor = dynamic(() => import("@uiw/react-md-editor"), { ssr: false });

const STATUS_COLORS: Record<string, string> = { DRAFT: "default", PUBLISHED: "green", ARCHIVED: "red" };

function EditorFields({
  title,
  body,
  editable,
  onTitleChange,
  onBodyChange,
  uploadRegistry,
  contentId,
}: {
  title: string;
  body: string;
  editable: boolean;
  onTitleChange: (value: string) => void;
  onBodyChange: (value: string) => void;
  uploadRegistry: PendingUploadRegistry;
  contentId: string;
}) {
  const [mode, setMode] = useState<"edit" | "preview">("edit");
  const editorCommands = useMemo(
    () => [
      ...getCommands(),
      createAttachmentCommand(uploadRegistry),
      createImageCommand(uploadRegistry),
      createVideoUploadCommand(uploadRegistry),
      videoLinkCommand,
    ],
    [uploadRegistry]
  );
  const components = useMemo(() => ({
    ...createVideoMarkdownComponents((assetId) => (
      <PrivateArticleVideo key={assetId} contentId={contentId} assetId={assetId} />
    )),
    a: EditorAttachmentLink,
    img: createSignedMarkdownImageRenderer((ids) => knowledgeContentService.getPreviewImageUrls(contentId, ids)),
  }), [contentId]);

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
      <div className="min-h-0 flex-1" data-color-mode="dark">
        <MDEditor
          value={body}
          onChange={(v) => onBodyChange(v || "")}
          height="100%"
          preview={mode}
          previewOptions={{ rehypePlugins: [rehypeExtractVideoFence], components }}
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
  const [pdfViewTab, setPdfViewTab] = useState<"original" | "extracted">("original");
  const [uploadRegistry] = useState(() => new PendingUploadRegistry());
  const [uploadProgress, setUploadProgress] = useState<UploadProgress | null>(null);

  const load = useCallback(async () => {
    setIsLoading(true);
    uploadRegistry.clear();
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
  const editableFields = canDraft && !isArchived;
  const isDirty = title !== content.title || body !== content.body;
  const isPdfImport = content.source === "IMPORT" && content.connectorKind === "PDF_UPLOAD";
  const returnTo = getSafeDashboardReturnPath(searchParams.get("returnTo"));
  const backDestination = returnTo ?? "/dashboard/knowledge/contents";
  const backLabel = returnTo
    ? getKnowledgeReturnLabel(searchParams.get("returnContext"))
    : "Back to knowledge";

  const patch = async (update: UpdateContentRequest, successMessage?: string) => {
    try {
      const updated = await knowledgeContentService.updateContent(content.id, update);
      setContent(updated);
      if (successMessage) toast.success(successMessage);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Update failed");
    }
  };

  const resolvePendingUploads = async (currentBody: string): Promise<string | null> => {
    try {
      const { body: resolvedBody, failed } = await uploadRegistry.resolve(currentBody, content.id, setUploadProgress);
      if (resolvedBody !== currentBody) setBody(resolvedBody);
      if (failed.length > 0) {
        toast.error(`Không tải lên được: ${failed.join(", ")} -- thử lưu lại`);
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
      const updated = await knowledgeContentService.updateContent(content.id, { title, body: resolvedBody });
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
      content: "This creates a version snapshot and, if “Use for Fin AI” is on, syncs it into the AI index.",
      okText: "Publish",
      onOk: async () => {
        setIsTransitioning(true);
        try {
          const resolvedBody = await resolvePendingUploads(body);
          if (resolvedBody === null) return;
          const edits =
            title !== content.title || resolvedBody !== content.body ? { title, body: resolvedBody } : undefined;
          const updated = await knowledgeContentService.publishContent(content.id, edits);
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
    if (!isDirty) {
      router.push(backDestination);
      return;
    }
    modal.confirm({
      title: "Discard unsaved changes?",
      content: "You have unsaved edits (including any newly picked images/videos) that will be lost.",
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
          const updated = await knowledgeContentService.archiveContent(content.id);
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

  return (
    <div className="flex h-full w-full flex-col">
      <div className="flex items-center justify-between border-b border-white/8 px-6 py-3">
        <div className="flex items-center gap-3">
          <Button type="text" icon={<ArrowLeftOutlined />} onClick={goBack} aria-label={backLabel}>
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
                Đang tải lên {uploadProgress.fileName}
                {uploadProgress.total > 1 && ` (${uploadProgress.index}/${uploadProgress.total})`} —{" "}
                {uploadProgress.percent}%
              </span>
            </span>
          )}
          {isTransitioning && !uploadProgress && <Spin size="small" />}
          {editableFields && (
            <Button onClick={saveDraft} loading={isSaving} disabled={!isDirty}>
              Save draft
            </Button>
          )}
          {canPublish && !isArchived && (
            <Button
              type="primary"
              icon={<CheckOutlined />}
              onClick={publish}
              disabled={isTransitioning || (content.status === "PUBLISHED" && !isDirty)}
            >
              {content.status === "PUBLISHED" ? "Republish" : "Publish"}
            </Button>
          )}
          {canPublish && !isArchived && (
            <Button icon={<InboxOutlined />} onClick={archive} disabled={isTransitioning}>
              Archive
            </Button>
          )}
          {canDelete && (
            <Button danger icon={<DeleteOutlined />} onClick={remove} disabled={isTransitioning}>
              Delete
            </Button>
          )}
        </div>
      </div>

      <div className="flex flex-1 overflow-hidden">
        <div className="flex h-full min-w-0 flex-1 flex-col p-6">
          {isPdfImport ? (
            <>
              <div className="mb-3 flex shrink-0 items-center justify-between gap-2">
                <div className="flex min-w-0 items-center gap-2 text-lg font-semibold text-white">
                  <FilePdfOutlined className="text-red-400/80" />
                  <span className="truncate">{content.title}</span>
                </div>
                <Segmented
                  value={pdfViewTab}
                  onChange={(value) => setPdfViewTab(value as "original" | "extracted")}
                  options={[
                    { label: "Original PDF", value: "original" },
                    { label: "Extracted content", value: "extracted" },
                  ]}
                />
              </div>
              {pdfViewTab === "original" ? (
                <div className="min-h-0 flex-1 overflow-hidden rounded-lg border border-white/8 bg-white/[0.02]">
                  <PdfOriginalPreview
                    key={content.id}
                    contentId={content.id}
                    title={content.title}
                    onShowExtracted={() => setPdfViewTab("extracted")}
                  />
                </div>
              ) : (
                <EditorFields
                  key={`${workspaceId}:${content.id}`}
                  contentId={content.id}
                  title={title}
                  body={body}
                  editable={editableFields}
                  onTitleChange={setTitle}
                  onBodyChange={setBody}
                  uploadRegistry={uploadRegistry}
                />
              )}
            </>
          ) : (
            <EditorFields
              key={`${workspaceId}:${content.id}`}
              contentId={content.id}
              title={title}
              body={body}
              editable={editableFields}
              onTitleChange={setTitle}
              onBodyChange={setBody}
              uploadRegistry={uploadRegistry}
            />
          )}
        </div>

        <div className="w-80 shrink-0 overflow-y-auto border-l border-white/8 p-4">
          <Tabs
            items={[
              {
                key: "metadata",
                label: "Metadata",
                children: (
                  <ContentMetadataPanel
                    content={content}
                    disabled={!editableFields}
                    onChange={(update) => patch(update)}
                  />
                ),
              },
              {
                key: "tags",
                label: "Tags",
                children: <ContentTagsPanel contentId={content.id} disabled={!editableFields} />,
              },
              {
                key: "translations",
                label: "Translations",
                children: <ContentTranslationsPanel content={content} disabled={!editableFields} />,
              },
              {
                key: "versions",
                label: "History",
                children: (
                  <ContentVersionsPanel
                    contentId={content.id}
                    onRestored={load}
                    canRestore={canPublish && !isArchived}
                  />
                ),
              },
            ]}
          />
        </div>
      </div>
    </div>
  );
}
