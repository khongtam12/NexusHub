"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Button, Empty, Progress, Segmented, Skeleton, Table, Tabs, Tag, Tooltip } from "antd";
import type { ColumnsType } from "antd/es/table";
import {
  knowledgeAnalyticsService,
  type ContentCitationRow,
  type HelpCenterAnalytics,
  type HelpCenterArticleStats,
  type KnowledgeAnalyticsOverview,
  type UncitedContentRow,
} from "@/services/knowledge-analytics.service";
import { HelpCenterFeedbackModal } from "./help-center-feedback-modal";

type RangeKey = "7" | "30" | "90" | "all";

const RANGE_OPTIONS: { label: string; value: RangeKey }[] = [
  { label: "7 days", value: "7" },
  { label: "30 days", value: "30" },
  { label: "90 days", value: "90" },
  { label: "All time", value: "all" },
];

function rangeDays(range: RangeKey): number | null {
  return range === "all" ? null : Number(range);
}

function needsReview(row: ContentCitationRow): boolean {
  return row.unsupportedCount > 0 || row.conflictingCount > 0 || row.supportedRatio < 0.5;
}

function lowHelpfulness(row: HelpCenterArticleStats): boolean {
  return row.helpfulRatio !== null && row.helpfulCount + row.notHelpfulCount >= 5 && row.helpfulRatio < 0.5;
}

function StatCard({ label, value, hint, href }: { label: string; value: string; hint?: string; href?: string }) {
  const body = (
    <div className="rounded-lg border border-white/5 bg-white/[0.03] p-4">
      <div className="text-xs text-slate-500">{label}</div>
      <div className="mt-1 text-2xl font-semibold text-white">{value}</div>
      {hint && <div className="mt-1 text-[11px] text-slate-500">{hint}</div>}
    </div>
  );
  return href ? (
    <Link href={href} className="block hover:opacity-90">
      {body}
    </Link>
  ) : (
    body
  );
}

export function AnalyticsPage() {
  const timezone = useWorkspaceTimezone();
  const router = useRouter();
  const [range, setRange] = useState<RangeKey>("30");
  const [overview, setOverview] = useState<KnowledgeAnalyticsOverview | null>(null);
  const [rows, setRows] = useState<ContentCitationRow[]>([]);
  const [uncited, setUncited] = useState<UncitedContentRow[]>([]);
  const [helpCenter, setHelpCenter] = useState<HelpCenterAnalytics | null>(null);
  const [feedbackTarget, setFeedbackTarget] = useState<HelpCenterArticleStats | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);

  const load = useCallback(async () => {
    setIsLoading(true);
    const days = rangeDays(range);
    try {
      const [nextOverview, nextRows, nextUncited, nextHelpCenter] = await Promise.all([
        knowledgeAnalyticsService.getOverview(days),
        knowledgeAnalyticsService.getContentCitations(days),
        knowledgeAnalyticsService.getUncitedContents(days),
        knowledgeAnalyticsService.getHelpCenter(days).catch((err) => {
          console.error("Failed to load help center analytics", err);
          return null;
        }),
      ]);
      setHelpCenter(nextHelpCenter);
      setOverview(nextOverview);
      setRows(nextRows.sort((a, b) => b.totalCitations - a.totalCitations));
      setUncited(nextUncited);
      setLoadFailed(false);
    } catch (err) {
      console.error("Failed to load analytics", err);
      setLoadFailed(true);
    } finally {
      setIsLoading(false);
    }
  }, [range]);

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    load();
  }, [load]);

  const openContent = (contentId: string) => router.push(`/dashboard/knowledge/contents/${contentId}`);

  const citationColumns: ColumnsType<ContentCitationRow> = [
    {
      title: "Content",
      key: "title",
      render: (_, row) =>
        row.contentId ? (
          <div className="flex items-center gap-2">
            <Button type="link" className="px-0" onClick={() => openContent(row.contentId!)}>
              {row.title || row.contentId}
            </Button>
            {needsReview(row) && <Tag color="red">Needs review</Tag>}
          </div>
        ) : (
          <Tooltip title="Content was deleted or is not tracked by knowledge-service">
            <span className="text-slate-500">{row.documentId}</span>
          </Tooltip>
        ),
    },
    {
      title: "Total citations",
      dataIndex: "totalCitations",
      key: "totalCitations",
      sorter: (a, b) => a.totalCitations - b.totalCitations,
    },
    {
      title: "Fin",
      dataIndex: "finCitations",
      key: "finCitations",
      sorter: (a, b) => a.finCitations - b.finCitations,
    },
    {
      title: "Copilot",
      dataIndex: "copilotCitations",
      key: "copilotCitations",
      sorter: (a, b) => a.copilotCitations - b.copilotCitations,
    },
    {
      title: "Supported",
      key: "supportedRatio",
      sorter: (a, b) => a.supportedRatio - b.supportedRatio,
      render: (_, row) => (
        <Progress
          percent={Math.round(row.supportedRatio * 100)}
          size="small"
          status={row.supportedRatio < 0.5 ? "exception" : undefined}
        />
      ),
    },
    {
      title: "Unsupported",
      dataIndex: "unsupportedCount",
      key: "unsupportedCount",
      sorter: (a, b) => a.unsupportedCount - b.unsupportedCount,
      render: (count: number) => (count > 0 ? <Tag color="red">{count}</Tag> : count),
    },
    {
      title: "Conflicting",
      dataIndex: "conflictingCount",
      key: "conflictingCount",
      sorter: (a, b) => a.conflictingCount - b.conflictingCount,
      render: (count: number) => (count > 0 ? <Tag color="red">{count}</Tag> : count),
    },
  ];

  const uncitedColumns: ColumnsType<UncitedContentRow> = [
    {
      title: "Content",
      key: "title",
      render: (_, row) => (
        <Button type="link" className="px-0" onClick={() => openContent(row.contentId)}>
          {row.title || row.contentId}
        </Button>
      ),
    },
    {
      title: "Available to",
      key: "audience",
      render: (_, row) => (
        <div className="flex gap-1">
          {row.finEnabled && <Tag>Fin</Tag>}
          {row.copilotEnabled && <Tag>Copilot</Tag>}
        </div>
      ),
    },
    {
      title: "Published",
      dataIndex: "publishedAt",
      key: "publishedAt",
      render: (value: string | null) => formatWorkspaceTimestamp(value, timezone),
    },
    {
      title: "Last updated",
      dataIndex: "updatedAt",
      key: "updatedAt",
      render: (value: string | null) => formatWorkspaceTimestamp(value, timezone),
    },
  ];

  const helpCenterColumns: ColumnsType<HelpCenterArticleStats> = [
    {
      title: "Article",
      key: "title",
      render: (_, row) => (
        <div className="flex items-center gap-2">
          {row.title ? (
            <Button type="link" className="px-0" onClick={() => openContent(row.contentId)}>
              {row.title}
            </Button>
          ) : (
            <span className="text-slate-500">{row.contentId}</span>
          )}
          {!row.live && (
            <Tooltip title="No longer shown on the Help Center (unpublished, hidden or deleted)">
              <Tag>Not live</Tag>
            </Tooltip>
          )}
          {lowHelpfulness(row) && <Tag color="red">Needs review</Tag>}
        </div>
      ),
    },
    {
      title: "Views",
      dataIndex: "views",
      key: "views",
      defaultSortOrder: "descend",
      sorter: (a, b) => a.views - b.views,
    },
    {
      title: "👍",
      dataIndex: "helpfulCount",
      key: "helpfulCount",
      sorter: (a, b) => a.helpfulCount - b.helpfulCount,
    },
    {
      title: "👎",
      dataIndex: "notHelpfulCount",
      key: "notHelpfulCount",
      sorter: (a, b) => a.notHelpfulCount - b.notHelpfulCount,
      render: (value: number, row) =>
        value > 0 ? (
          <Tooltip title="See reasons and comments">
            <Button type="link" className="px-0" onClick={() => setFeedbackTarget(row)}>
              {value}
            </Button>
          </Tooltip>
        ) : (
          value
        ),
    },
    {
      title: "Helpful",
      key: "helpfulRatio",
      sorter: (a, b) => (a.helpfulRatio ?? -1) - (b.helpfulRatio ?? -1),
      render: (_, row) =>
        row.helpfulRatio === null ? (
          <span className="text-slate-500">—</span>
        ) : (
          <Progress
            percent={Math.round(row.helpfulRatio * 100)}
            size="small"
            status={lowHelpfulness(row) ? "exception" : undefined}
          />
        ),
    },
  ];

  const helpCenterRatio =
    helpCenter?.helpfulRatio === null || helpCenter?.helpfulRatio === undefined
      ? "—"
      : `${Math.round(helpCenter.helpfulRatio * 100)}%`;

  const handoffRate =
    overview?.handoffRate === null || overview?.handoffRate === undefined
      ? "—"
      : `${Math.round(overview.handoffRate * 100)}%`;

  return (
    <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
      <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" className="h-4 w-4 text-white">
              <path d="M3 3v18h18" />
              <path d="m19 9-5 5-4-4-3 3" />
            </svg>
          </span>
          <h1 className="text-lg font-bold tracking-tight text-white">Content performance</h1>
        </div>
        <Segmented value={range} onChange={(v) => setRange(v as RangeKey)} options={RANGE_OPTIONS} />
      </div>

      <div className="flex-1 overflow-y-auto p-6">
        <p className="mb-4 text-xs text-slate-500">
        How often each article was cited by Fin and Copilot, and how often the citation held up under verification.
        Unsupported/conflicting counts above zero are worth reviewing — the AI cited the article but its answer
        didn&apos;t match, which usually means the content is outdated or ambiguous.
      </p>

      {isLoading ? (
        <Skeleton active />
      ) : loadFailed ? (
        <Empty description="Failed to load analytics">
          <Button onClick={load}>Retry</Button>
        </Empty>
      ) : (
        <>
          {overview && (
            <div className="mb-6 grid grid-cols-2 gap-3 lg:grid-cols-5">
              <StatCard
                label="Fin answers using knowledge"
                value={String(overview.finAnsweredTurns)}
                hint="Turns Fin completed with at least one citation"
              />
              <StatCard label="Handed off to a teammate" value={String(overview.handoffs)} />
              <StatCard
                label="Handoff rate"
                value={handoffRate}
                hint="Handoffs ÷ (answers using knowledge + handoffs)"
              />
              <StatCard
                label="Copilot answers from knowledge"
                value={String(overview.copilotSuggestions)}
                hint="Copilot replies that cited content; ticket lookups are not counted"
              />
              <StatCard
                label="New gap suggestions"
                value={String(overview.newGapSuggestions)}
                hint="Open now, not limited to the range"
                href="/dashboard/knowledge/gap-suggestions"
              />
            </div>
          )}

          <Tabs
            items={[
              {
                key: "cited",
                label: `Cited content (${rows.length})`,
                children:
                  rows.length === 0 ? (
                    <Empty description="No citations recorded in this period" />
                  ) : (
                    <Table rowKey="documentId" columns={citationColumns} dataSource={rows} pagination={false} />
                  ),
              },
              {
                key: "uncited",
                label: `Not cited (${uncited.length})`,
                children: (
                  <>
                    <p className="mb-3 text-xs text-slate-500">
                      Published content available to Fin or Copilot that wasn&apos;t cited in this period. It may be
                      outdated, duplicated by another article, or hard for the AI to find.
                    </p>
                    {uncited.length === 0 ? (
                      <Empty description="Every published article was cited in this period" />
                    ) : (
                      <Table
                        rowKey="contentId"
                        columns={uncitedColumns}
                        dataSource={uncited}
                        pagination={uncited.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
                      />
                    )}
                  </>
                ),
              },
              {
                key: "help-center",
                label: helpCenter ? `Help Center (${helpCenter.articles.length})` : "Help Center",
                children: !helpCenter ? (
                  <Empty description="Failed to load Help Center statistics">
                    <Button onClick={load}>Retry</Button>
                  </Empty>
                ) : (
                  <>
                    <div className="mb-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
                      <StatCard label="Article views" value={String(helpCenter.totalViews)} />
                      <StatCard label="Helpful votes" value={String(helpCenter.totalHelpful)} />
                      <StatCard label="Not helpful votes" value={String(helpCenter.totalNotHelpful)} />
                      <StatCard label="Helpful rate" value={helpCenterRatio} hint="👍 ÷ all votes" />
                    </div>
                    <p className="mb-3 text-xs text-slate-500">
                      Views are counted once per visitor session and saved every minute, so the latest views can take
                      a moment to appear. Articles with at least 5 votes and under 50% helpful are marked for review.
                    </p>
                    {helpCenter.articles.length === 0 ? (
                      <Empty description="No articles are published to the Help Center" />
                    ) : (
                      <Table
                        rowKey="contentId"
                        columns={helpCenterColumns}
                        dataSource={helpCenter.articles}
                        pagination={helpCenter.articles.length > 20 ? { pageSize: 20, showSizeChanger: false } : false}
                      />
                    )}
                  </>
                ),
              },
            ]}
          />
        </>
      )}
      {feedbackTarget && (
        <HelpCenterFeedbackModal
          key={`${feedbackTarget.contentId}-${range}`}
          contentId={feedbackTarget.contentId}
          title={feedbackTarget.title}
          days={rangeDays(range)}
          onClose={() => setFeedbackTarget(null)}
        />
      )}
      </div>
    </div>
  );
}
