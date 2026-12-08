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
import type { ConnectorKind } from "@/services/knowledge-source.service";
import type { ContentType } from "@/services/knowledge-content.service";
import {
  useKnowledgeSourceGroups,
  type SourceGroup,
  type SourceGroupKind,
} from "./hooks/use-knowledge-source-groups";
import { CreateSourceModal } from "./components/create-source-modal";
import { NewContentEntryModal } from "./components/new-content-entry-modal";

type TabKey = "all" | "fin" | "copilot" | "helpcenter";

interface TabConfig {
  key: TabKey;
  label: string;
  metric: "totalActive" | "finCount" | "copilotCount" | "helpcenterCount";
  channelParam?: "finEnabled" | "copilotEnabled" | "helpcenterEnabled";
}

const TABS: TabConfig[] = [
  { key: "all", label: "All sources", metric: "totalActive" },
  {
    key: "fin",
    label: "AI Agent",
    metric: "finCount",
    channelParam: "finEnabled",
  },
  {
    key: "copilot",
    label: "Copilot",
    metric: "copilotCount",
    channelParam: "copilotEnabled",
  },
  {
    key: "helpcenter",
    label: "Help Center",
    metric: "helpcenterCount",
    channelParam: "helpcenterEnabled",
  },
];

const GROUP_ORDER: SourceGroupKind[] = [
  "PUBLIC_ARTICLE",
  "INTERNAL_ARTICLE",
  "SNIPPET",
  "WEBSITE",
  "DOCUMENT",
  "GITHUB",
];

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
    return tab.key === "all"
      ? `No ${meta.nounPlural} yet`
      : `No ${meta.nounPlural} for ${tab.label}`;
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
  const canManageHelpCenter = hasPermission("knowledge:publish_articles");
  const activeWorkspaceId = useActiveWorkspace();

  const { groups, isLoading, reload } = useKnowledgeSourceGroups();

  const [manualType, setManualType] = useState<ContentType | null>(null);
  const [createSourceKind, setCreateSourceKind] =
    useState<ConnectorKind | null>(null);

  const tabItems = useMemo(
    () => TABS.map((t) => ({ key: t.key, label: t.label })),
    [],
  );

  const goToTab = (key: string) => {
    router.push(`/dashboard/knowledge/sources?tab=${key}`);
  };

  const rowHref = (kind: SourceGroupKind): string => {
    const meta = GROUP_META[kind];
    if (meta.origin === "external") {
      const params = new URLSearchParams();
      if (meta.connectorKind) params.set("connectorKind", meta.connectorKind);
      if (activeTab.key === "fin" || activeTab.key === "copilot") {
        params.set("channel", activeTab.key);
      }
      return `/dashboard/knowledge/sources/manage?${params.toString()}`;
    }
    const params = new URLSearchParams({ type: kind });
    if (activeTab.channelParam) params.set(activeTab.channelParam, "true");
    return `/dashboard/knowledge/contents?${params.toString()}`;
  };

  const handleRowClick = (kind: SourceGroupKind) => {
    router.push(rowHref(kind));
  };

  const handleCta = (kind: SourceGroupKind, group: SourceGroup) => {
    const meta = GROUP_META[kind];
    if (meta.origin === "manual") {
      setManualType(kind as ContentType);
      return;
    }
    if (kind !== "GITHUB" && group.sourceCount === 0) {
      setCreateSourceKind(meta.connectorKind ?? null);
      return;
    }
    router.push(rowHref(kind));
  };

  const ctaLabel = (kind: SourceGroupKind, group: SourceGroup): string => {
    const meta = GROUP_META[kind];
    if (meta.origin === "manual") return "Add article";
    if (kind === "GITHUB")
      return group.sourceCount === 0 ? "Connect or add repo" : "Manage";
    if (group.sourceCount === 0)
      return kind === "WEBSITE" ? "Sync or Import" : "Upload document";
    return "Manage";
  };

  return (
    <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
      <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <GlobalOutlined className="text-sm text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold tracking-tight text-white leading-tight">
              Knowledge overview
            </h1>
            <p className="text-xs text-slate-400">
              Manual articles and external sources powering Fin AI, Copilot, and
              Help Center.
            </p>
          </div>
        </div>
        {canManageSources && (
          <button
            type="button"
            onClick={() => router.push("/dashboard/knowledge/sources/manage")}
            className="flex cursor-pointer items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-medium text-slate-200 transition hover:bg-white/10 hover:text-white"
          >
            <SettingOutlined className="text-xs" />
            <span>Manage external sources</span>
          </button>
        )}
      </div>

      <div className="flex-1 overflow-y-auto p-6">
        <Tabs
          activeKey={activeTab.key}
          items={tabItems}
          onChange={goToTab}
          className="mb-2"
        />

        {}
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
                    onClick={() =>
                      router.push("/dashboard/knowledge/help-center")
                    }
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
          <div className="space-y-6">
            {(activeTab.key === "helpcenter"
              ? [
                  {
                    title: "Manual content",
                    subtitle: "Written directly in NexusHub",
                    kinds: ["PUBLIC_ARTICLE"] as SourceGroupKind[],
                  },
                ]
              : [
                  {
                    title: "Manual content",
                    subtitle:
                      "Articles and snippets written directly in NexusHub",
                    kinds: [
                      "PUBLIC_ARTICLE",
                      "INTERNAL_ARTICLE",
                      "SNIPPET",
                    ] as SourceGroupKind[],
                  },
                  {
                    title: "External sources",
                    subtitle:
                      "Connected websites, PDF documents, and GitHub repositories synced into Content",
                    kinds: [
                      "WEBSITE",
                      "DOCUMENT",
                      "GITHUB",
                    ] as SourceGroupKind[],
                  },
                ]
            ).map((section) => (
              <div key={section.title} className="space-y-2">
                <div className="flex items-baseline justify-between gap-2 px-1">
                  <h2 className="text-xs font-semibold uppercase tracking-wider text-slate-400">
                    {section.title}
                  </h2>
                  <span className="text-[11px] text-slate-500">
                    {section.subtitle}
                  </span>
                </div>
                <div className="flex flex-col gap-2">
                  {section.kinds.map((kind) => {
                    const group = groups[kind];
                    const meta = GROUP_META[kind];
                    const canShowCta =
                      meta.origin === "manual"
                        ? canAddContent
                        : canManageSources;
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
                        <span className="text-lg text-slate-400">
                          {meta.icon}
                        </span>
                        <span className="flex-1 text-sm font-medium text-white">
                          {meta.label}
                        </span>
                        <span className="text-xs text-slate-500">
                          {formatCount(count, meta, activeTab)}
                        </span>
                        {canShowCta && (
                          <Button
                            size="small"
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
              </div>
            ))}
          </div>
        )}

        {manualType && (
          <NewContentEntryModal
            folderId={null}
            initialManualType={manualType}
            onClose={() => setManualType(null)}
          />
        )}
        {createSourceKind && (
          <CreateSourceModal
            initialConnectorKind={createSourceKind}
            onClose={() => setCreateSourceKind(null)}
            onCreated={(sourceId, runId, startedRuns) => {
              const kind = createSourceKind;
              setCreateSourceKind(null);
              const run =
                sourceId && runId ? { sourceId, runId } : startedRuns?.[0];
              if (!run) {
                reload();
                return;
              }
              // Manage sources follows the first sync and reports what was added, flagged or skipped.
              const params = new URLSearchParams({
                connectorKind: kind,
                justCreatedSourceId: run.sourceId,
                justCreatedRunId: run.runId,
              });
              router.push(`/dashboard/knowledge/sources/manage?${params.toString()}`);
            }}
          />
        )}
      </div>
    </div>
  );
}
