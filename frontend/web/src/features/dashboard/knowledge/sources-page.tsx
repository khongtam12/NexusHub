"use client";

import type { ReactNode } from "react";
import { useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Alert, Button, Skeleton, Space, Tabs } from "antd";
import {
  ExportOutlined,
  FileTextOutlined,
  FilePdfOutlined,
  GithubOutlined,
  GlobalOutlined,
  LockOutlined,
  SettingOutlined,
  SnippetsOutlined,
} from "@ant-design/icons";
import { usePermissions } from "@/hooks/use-permissions";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import type { ConnectorKind } from "@/services/knowledge-source.service";
import type { ContentType } from "@/services/knowledge-content.service";
import { useKnowledgeSourceGroups, type SourceGroup, type SourceGroupKind } from "./hooks/use-knowledge-source-groups";
import { createUntitledContent } from "./lib/create-untitled-content";
import { CreateSourceModal } from "./components/create-source-modal";

// F2 (knowledge-f2-sources-tabs-plan-v0.1.md) -- trang Sources trở thành
// tổng quan 4 tab kênh, thay cho bảng phẳng liệt kê source (chuyển sang
// `/dashboard/knowledge/sources/manage`, xem manage-sources-page.tsx).
//
// KHÔNG có 6 ảnh UI Intercom thật để đối chiếu trong phiên dựng trang này
// -- bố cục dưới đây là suy luận có cơ sở từ chính văn v0.2 §6.2 (đặc biệt
// ví dụ "No snippets for AI Agent"), không phải sao chép ảnh gốc. Nếu bố
// cục thật khác, đây là nơi cần sửa trước tiên (§7 rủi ro R1 của tài liệu
// trên).

type TabKey = "all" | "fin" | "copilot" | "helpcenter";

interface TabConfig {
  key: TabKey;
  label: string;
  metric: "totalActive" | "finCount" | "copilotCount" | "helpcenterCount";
  // undefined cho tab "All sources" -- không thêm điều kiện kênh khi lọc
  // sang Content (D6).
  channelParam?: "finEnabled" | "copilotEnabled" | "helpcenterEnabled";
}

const TABS: TabConfig[] = [
  { key: "all", label: "All sources", metric: "totalActive" },
  { key: "fin", label: "AI Agent", metric: "finCount", channelParam: "finEnabled" },
  { key: "copilot", label: "Copilot", metric: "copilotCount", channelParam: "copilotEnabled" },
  { key: "helpcenter", label: "Help Center", metric: "helpcenterCount", channelParam: "helpcenterEnabled" },
];

const GROUP_ORDER: SourceGroupKind[] = ["PUBLIC_ARTICLE", "INTERNAL_ARTICLE", "SNIPPET", "WEBSITE", "DOCUMENT", "GITHUB"];

interface GroupMeta {
  label: string;
  icon: ReactNode;
  nounSingular: string;
  nounPlural: string;
  origin: "manual" | "external";
  connectorKind?: ConnectorKind;
}

const GROUP_META: Record<SourceGroupKind, GroupMeta> = {
  PUBLIC_ARTICLE: {
    label: "Public articles",
    icon: <FileTextOutlined />,
    nounSingular: "article",
    nounPlural: "articles",
    origin: "manual",
  },
  INTERNAL_ARTICLE: {
    label: "Internal articles",
    icon: <LockOutlined />,
    nounSingular: "article",
    nounPlural: "articles",
    origin: "manual",
  },
  SNIPPET: {
    label: "Snippets",
    icon: <SnippetsOutlined />,
    nounSingular: "snippet",
    nounPlural: "snippets",
    origin: "manual",
  },
  WEBSITE: {
    label: "Websites",
    icon: <GlobalOutlined />,
    nounSingular: "article",
    nounPlural: "articles",
    origin: "external",
    connectorKind: "WEBSITE_CRAWL",
  },
  DOCUMENT: {
    label: "Documents",
    icon: <FilePdfOutlined />,
    nounSingular: "document",
    nounPlural: "documents",
    origin: "external",
    connectorKind: "PDF_UPLOAD",
  },
  // Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D3) -- trước
  // đây KHÔNG có dòng nào cho GitHub trên mặt tiền dù backend đã xong từ B4
  // -- lý do người dùng phải "đi vòng qua Website" mới tới được GitHub.
  GITHUB: {
    label: "GitHub",
    icon: <GithubOutlined />,
    nounSingular: "article",
    nounPlural: "articles",
    origin: "external",
    connectorKind: "GITHUB",
  },
};

function formatCount(metric: number, meta: GroupMeta, tab: TabConfig): string {
  if (metric === 0) {
    return tab.key === "all" ? `No ${meta.nounPlural} yet` : `No ${meta.nounPlural} for ${tab.label}`;
  }
  return `${metric} ${metric === 1 ? meta.nounSingular : meta.nounPlural}`;
}

export function SourcesPage() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const activeTabKey = (searchParams.get("tab") as TabKey | null) ?? "all";
  const activeTab = TABS.find((t) => t.key === activeTabKey) ?? TABS[0];

  const { hasPermission } = usePermissions();
  const canAddContent = hasPermission("knowledge:manage_content");
  const canManageSources = hasPermission("knowledge:manage_sources");
  // knowledge-helpcenter-admin-plan-v0.1.md §2 D7 -- cùng key với sidebar
  // (knowledge-nav-sidebar.tsx), không thêm permission mới.
  const canManageHelpCenter = hasPermission("knowledge:publish_articles");
  // Trang public thật đã có (Epic 5.2, /help/[tenantId]) nhưng chưa ai link
  // tới nó từ dashboard -- người quản trị bật "Show on Help Center" xong
  // không biết vào đâu xem. tenantId lấy qua hook chung toàn app, không bắt
  // người dùng tự tra ID.
  const activeWorkspaceId = useActiveWorkspace();

  const { groups, isLoading, reload } = useKnowledgeSourceGroups();

  // F3 (knowledge-f3-unified-new-content-plan-v0.1.md §4.2 D3) -- "Add
  // article" tạo tức thời qua createUntitledContent dùng chung, không còn
  // mở CreateContentModal -- cùng hành động phải cho cùng cảm giác bất kể
  // bấm từ Sources hay từ "+ New content" ở trang Content.
  const [creatingKind, setCreatingKind] = useState<SourceGroupKind | null>(null);
  const [createSourceKind, setCreateSourceKind] = useState<ConnectorKind | null>(null);

  const tabItems = useMemo(
    () => TABS.map((t) => ({ key: t.key, label: t.label })),
    []
  );

  const goToTab = (key: string) => {
    router.push(`/dashboard/knowledge/sources?tab=${key}`);
  };

  const rowHref = (kind: SourceGroupKind): string => {
    const meta = GROUP_META[kind];
    if (meta.origin === "external") {
      return `/dashboard/knowledge/sources/manage?connectorKind=${meta.connectorKind}`;
    }
    const params = new URLSearchParams({ type: kind });
    if (activeTab.channelParam) params.set(activeTab.channelParam, "true");
    return `/dashboard/knowledge/contents?${params.toString()}`;
  };

  const handleRowClick = (kind: SourceGroupKind) => {
    router.push(rowHref(kind));
  };

  const handleCta = async (kind: SourceGroupKind, group: SourceGroup) => {
    const meta = GROUP_META[kind];
    if (meta.origin === "manual") {
      setCreatingKind(kind);
      try {
        const content = await createUntitledContent(kind as ContentType, null);
        router.push(`/dashboard/knowledge/contents/${content.id}`);
      } catch (err) {
        toast.error(err instanceof ApiError ? err.message : "Failed to create content");
        setCreatingKind(null);
      }
      return;
    }
    // GitHub có 2 luồng tạo khác nhau (public repo dán tay -- B4, connect
    // account -- B5), không như Website/PDF chỉ có 1 luồng duy nhất. Không
    // giả định người dùng muốn luồng nào khi chưa có source nào -- luôn đưa
    // sang Manage Sources, nơi GithubConnectionPanel hiện cả 2 lựa chọn.
    if (kind !== "GITHUB" && group.sourceCount === 0) {
      setCreateSourceKind(meta.connectorKind ?? null);
      return;
    }
    router.push(rowHref(kind));
  };

  const ctaLabel = (kind: SourceGroupKind, group: SourceGroup): string => {
    const meta = GROUP_META[kind];
    if (meta.origin === "manual") return "Add article";
    if (kind === "GITHUB") return group.sourceCount === 0 ? "Connect or add repo" : "Manage";
    if (group.sourceCount === 0) return kind === "WEBSITE" ? "Sync or Import" : "Upload document";
    return "Manage";
  };

  return (
    <div className="p-6">
      <div className="mb-4 flex items-center justify-between">
        <h1 className="text-lg font-semibold text-white">Sources</h1>
        {canManageSources && (
          <Button
            type="text"
            icon={<SettingOutlined />}
            onClick={() => router.push("/dashboard/knowledge/sources/manage")}
          >
            Manage sources
          </Button>
        )}
      </div>

      <Tabs activeKey={activeTab.key} items={tabItems} onChange={goToTab} className="mb-2" />

      {/* Help Center admin ĐÃ CÓ (knowledge-helpcenter-admin-plan-v0.1.md +
          -ui-polish-plan-v0.1.md): /dashboard/knowledge/help-center có
          branding, categories và danh sách bài đang live. Banner này chỉ còn
          nhiệm vụ dẫn đường -- tab vẫn là số đếm theo kênh như 3 tab kia,
          KHÔNG dựng lại quản lý bài ở đây (D8/D9). */}
      {activeTab.key === "helpcenter" && (
        <Alert
          type="info"
          showIcon
          className="mb-3"
          title="Help Center is live"
          description="Counts below are articles enabled for Help Center. Branding, categories and the list of live articles live in Help Center settings."
          action={
            <Space size="small">
              {canManageHelpCenter && (
                <Button
                  size="small"
                  type="primary"
                  icon={<SettingOutlined />}
                  onClick={() => router.push("/dashboard/knowledge/help-center")}
                >
                  Help Center settings
                </Button>
              )}
              {activeWorkspaceId && (
                <Button
                  size="small"
                  type="default"
                  icon={<ExportOutlined />}
                  href={`/help/${activeWorkspaceId}`}
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  Open Help Center
                </Button>
              )}
            </Space>
          }
        />
      )}

      {isLoading ? (
        <Skeleton active paragraph={{ rows: 5 }} title={false} />
      ) : (
        <div className="flex flex-col gap-2">
          {GROUP_ORDER.map((kind) => {
            const group = groups[kind];
            const meta = GROUP_META[kind];
            // Tab Help Center trước đây bị khoá cứng (không click, không CTA)
            // vì chưa có trang admin. Trang admin đã có nên tab này hành xử
            // đúng như 3 tab kia: click ra Content đã lọc sẵn
            // helpcenterEnabled=true.
            const canShowCta = meta.origin === "manual" ? canAddContent : canManageSources;
            const count = group[activeTab.metric];

            return (
              <div
                key={kind}
                role="button"
                tabIndex={0}
                onClick={() => handleRowClick(kind)}
                onKeyDown={(e) => {
                  if (e.key === "Enter") handleRowClick(kind);
                }}
                className="flex cursor-pointer items-center gap-3 rounded-xl border border-white/8 bg-white/[0.02] px-4 py-3 transition hover:bg-white/5"
              >
                <span className="text-lg text-slate-400">{meta.icon}</span>
                <span className="flex-1 text-sm font-medium text-white">{meta.label}</span>
                <span className="text-xs text-slate-500">{formatCount(count, meta, activeTab)}</span>
                {canShowCta && (
                  <Button
                    size="small"
                    loading={creatingKind === kind}
                    onClick={(e) => {
                      e.stopPropagation();
                      handleCta(kind, group);
                    }}
                  >
                    {ctaLabel(kind, group)}
                  </Button>
                )}
              </div>
            );
          })}
        </div>
      )}

      {createSourceKind && (
        <CreateSourceModal
          initialConnectorKind={createSourceKind}
          onClose={() => setCreateSourceKind(null)}
          onCreated={() => {
            setCreateSourceKind(null);
            reload();
          }}
        />
      )}
    </div>
  );
}
