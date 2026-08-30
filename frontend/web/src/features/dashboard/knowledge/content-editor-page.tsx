"use client";

import { useCallback, useEffect, useState } from "react";
import dynamic from "next/dynamic";
import { getCommands } from "@uiw/react-md-editor/commands";
import { useParams, useRouter } from "next/navigation";
import { App, Button, Input, Skeleton, Spin, Tabs, Tag } from "antd";
import { ArrowLeftOutlined, CheckOutlined, FilePdfOutlined, InboxOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import {
  knowledgeContentService,
  type ContentResponse,
  type UpdateContentRequest,
} from "@/services/knowledge-content.service";
import { knowledgeSourceService } from "@/services/knowledge-source.service";
import { ContentMetadataPanel } from "./components/content-metadata-panel";
import { ContentTagsPanel } from "./components/content-tags-panel";
import { ContentTranslationsPanel } from "./components/content-translations-panel";
import { ContentVersionsPanel } from "./components/content-versions-panel";
import { attachmentCommand, videoLinkCommand } from "./components/editor-commands";

// @uiw/react-md-editor dùng CodeMirror (chỉ chạy được ở browser) -- phải
// dynamic import tắt SSR, khớp cách Next.js App Router xử lý mọi thư viện
// chỉ chạy client-side (knowledge-frontend-plan-v0.1.md §3.2 quyết định #1).
const MDEditor = dynamic(() => import("@uiw/react-md-editor"), { ssr: false });

// F4 (knowledge-f4-editor-plan-v0.1.md §4.1/D10) -- giữ nguyên bộ lệnh mặc
// định (đã có sẵn ảnh/bảng/trích dẫn/divider/code/danh sách), chỉ nối
// thêm 2 lệnh còn thiếu. Không viết lại toolbar.
const EDITOR_COMMANDS = [...getCommands(), attachmentCommand, videoLinkCommand];

const STATUS_COLORS: Record<string, string> = { DRAFT: "default", PUBLISHED: "green", ARCHIVED: "red" };

export function ContentEditorPage() {
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const { hasPermission } = usePermissions();
  const { modal } = App.useApp();
  const canDraft = hasPermission("knowledge:draft_articles");
  const canPublish = hasPermission("knowledge:publish_articles");

  const [content, setContent] = useState<ContentResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [isSaving, setIsSaving] = useState(false);
  const [isTransitioning, setIsTransitioning] = useState(false);
  // F9 -- PDF upload sinh ra content bằng cách trích text tự động
  // (KnowledgeSourceService.extractPdfText), không phải bài viết soạn tay.
  // Cột trái (Title input + MDEditor) chỉ hợp lý cho content viết tay; với
  // PDF phải thay bằng preview file gốc -- KHÔNG đụng panel phải (Metadata/
  // Tags/Translations/History, Publish/Archive) vẫn hoạt động y hệt.
  const [pdfFileUrl, setPdfFileUrl] = useState<string | null>(null);

  const load = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await knowledgeContentService.getContent(params.id);
      setContent(data);
      setTitle(data.title);
      setBody(data.body);
    } catch {
      toast.error("Content not found");
      router.push("/dashboard/knowledge/contents");
    } finally {
      setIsLoading(false);
    }
  }, [params.id, router]);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    if (!content || content.source !== "IMPORT" || !content.sourceId) {
      setPdfFileUrl(null);
      return;
    }
    let cancelled = false;
    knowledgeSourceService
      .listSources()
      .then((sources) => {
        if (cancelled) return;
        const source = sources.find((s) => s.id === content.sourceId);
        if (!source || source.connectorKind !== "PDF_UPLOAD") return;
        try {
          const config = JSON.parse(source.config) as { fileUrl?: string };
          if (config.fileUrl) setPdfFileUrl(config.fileUrl);
        } catch {
          // config không parse được -- không có gì để preview, giữ null
        }
      })
      .catch(() => {
        // im lặng -- không chặn phần còn lại của editor (panel phải vẫn phải chạy)
      });
    return () => {
      cancelled = true;
    };
    // Chỉ phụ thuộc 3 field thật sự dùng -- không đưa cả `content` vào deps,
    // tránh fetch lại source list mỗi lần patch() đổi field khác (Fin AI,
    // folder...) không liên quan tới việc preview PDF.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [content?.id, content?.source, content?.sourceId]);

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

  const patch = async (update: UpdateContentRequest, successMessage?: string) => {
    try {
      const updated = await knowledgeContentService.updateContent(content.id, update);
      setContent(updated);
      if (successMessage) toast.success(successMessage);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Update failed");
    }
  };

  const saveDraft = async () => {
    setIsSaving(true);
    try {
      const updated = await knowledgeContentService.updateContent(content.id, { title, body });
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
          // Gộp sửa dở + publish vào 1 lệnh -- gọi updateContent() rồi
          // publishContent() riêng ra 2 dòng version (EDIT + PUBLISH) giống
          // hệt nhau cho đúng 1 lần bấm "Republish" (bug tìm thấy lúc test E4).
          const updated = await knowledgeContentService.publishContent(
            content.id,
            isDirty ? { title, body } : undefined,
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

  return (
    <div className="flex h-full w-full flex-col">
      <div className="flex items-center justify-between border-b border-white/8 px-6 py-3">
        <div className="flex items-center gap-3">
          <Button type="text" icon={<ArrowLeftOutlined />} onClick={() => router.push("/dashboard/knowledge/contents")} />
          <Tag color={STATUS_COLORS[content.status]}>{content.status}</Tag>
          <span className="text-xs text-slate-500">{content.type}</span>
        </div>
        <div className="flex items-center gap-2">
          {isTransitioning && <Spin size="small" />}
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
        </div>
      </div>

      <div className="flex flex-1 overflow-hidden">
        <div className="flex h-full min-w-0 flex-1 flex-col p-6">
          {pdfFileUrl ? (
            <>
              <div className="mb-3 flex shrink-0 items-center gap-2 text-lg font-semibold text-white">
                <FilePdfOutlined className="text-red-400/80" />
                <span className="truncate">{content.title}</span>
              </div>
              <div className="min-h-0 flex-1 overflow-hidden rounded-lg border border-white/8 bg-white/[0.02]">
                <iframe src={pdfFileUrl} title={content.title} className="h-full w-full" />
              </div>
            </>
          ) : (
            <>
              <Input
                className="mb-4 w-full shrink-0 text-lg font-semibold"
                size="large"
                placeholder="Title"
                value={title}
                disabled={!editableFields}
                onChange={(e) => setTitle(e.target.value)}
              />
              <div className="min-h-0 flex-1" data-color-mode="dark">
                <MDEditor
                  value={body}
                  onChange={(v) => setBody(v || "")}
                  height="100%"
                  preview="edit"
                  commands={EDITOR_COMMANDS}
                  hideToolbar={!editableFields}
                  textareaProps={{ disabled: !editableFields }}
                />
              </div>
            </>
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
                children: <ContentVersionsPanel contentId={content.id} onRestored={load} />,
              },
            ]}
          />
        </div>
      </div>
    </div>
  );
}
