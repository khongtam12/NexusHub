"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { Button, Table, Tag, Tooltip, type TableColumnsType } from "antd";
import { EditOutlined, ExportOutlined, EyeOutlined, FilePdfOutlined, GithubOutlined, GlobalOutlined, InfoCircleOutlined } from "@ant-design/icons";
import type { ContentSummaryResponse } from "@/services/knowledge-content.service";
import type { ConnectorKind } from "@/services/knowledge-source.service";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";

const TYPE_LABELS: Record<string, string> = {
  PUBLIC_ARTICLE: "Public article",
  INTERNAL_ARTICLE: "Internal article",
  SNIPPET: "Snippet",
};

const CONNECTOR_ICON: Record<ConnectorKind, React.ReactNode> = {
  WEBSITE_CRAWL: <GlobalOutlined />,
  PDF_UPLOAD: <FilePdfOutlined />,
  GITHUB: <GithubOutlined />,
};
const CONNECTOR_LABEL: Record<ConnectorKind, string> = {
  WEBSITE_CRAWL: "Website",
  PDF_UPLOAD: "PDF",
  GITHUB: "GitHub",
};

const STATUS_COLORS: Record<string, string> = {
  DRAFT: "default",
  PUBLISHED: "green",
  ARCHIVED: "red",
};

interface ContentTableProps {
  contents: ContentSummaryResponse[];
  isLoading: boolean;
  onSelectContent: (id: string) => void;
  onPreviewContent?: (id: string) => void;
  page: number;
  pageSize: number;
  totalElements: number;
  onPageChange: (page: number) => void;
  selectedRowKeys: string[];
  onSelectionChange: (keys: string[]) => void;
  emptyText?: string;
}

export function ContentTable({
  contents,
  isLoading,
  onSelectContent,
  onPreviewContent,
  page,
  pageSize,
  totalElements,
  onPageChange,
  selectedRowKeys,
  onSelectionChange,
  emptyText = "No content found",
}: ContentTableProps) {
  const timezone = useWorkspaceTimezone();
  const activeWorkspaceId = useActiveWorkspace();
  const columns: TableColumnsType<ContentSummaryResponse> = [
    {
      title: "Title",
      key: "title",
      render: (_, record) => <span className="text-sm font-semibold text-white">{record.title || "Untitled"}</span>,
    },
    {
      title: "Type",
      key: "type",
      render: (_, record) => TYPE_LABELS[record.type] || record.type,
    },
    {
      title: (
        <span className="inline-flex items-center gap-1">
          Source
          <Tooltip title="Whether this item was created manually/via AI suggestion or imported from a connected source (Website, PDF, or GitHub).">
            <InfoCircleOutlined className="cursor-help text-slate-400" />
          </Tooltip>
        </span>
      ),
      key: "connectorKind",
      render: (_, record) =>
        record.connectorKind ? (
          <span className="inline-flex items-center gap-1.5 text-sm text-slate-300">
            {CONNECTOR_ICON[record.connectorKind]}
            {CONNECTOR_LABEL[record.connectorKind]}
          </span>
        ) : (
          <span className="inline-flex items-center gap-1.5 text-sm text-slate-500">
            <EditOutlined />
            Manual
          </span>
        ),
    },
    {
      title: (
        <span className="inline-flex items-center gap-1">
          Status
          <Tooltip title="Publishing status of this item (separate from source sync status). DRAFT: not yet published or indexed for AI answers. PUBLISHED: live and indexed when Fin AI or Copilot is enabled. ARCHIVED: inactive.">
            <InfoCircleOutlined className="cursor-help text-slate-400" />
          </Tooltip>
        </span>
      ),
      key: "status",
      render: (_, record) => <Tag color={STATUS_COLORS[record.status]}>{record.status}</Tag>,
    },
    {
      title: "Fin AI",
      key: "finEnabled",
      render: (_, record) => (record.finEnabled ? <Tag color="orange">Enabled</Tag> : "-"),
    },
    {
      title: (
        <span className="inline-flex items-center gap-1">
          Help Center
          <Tooltip title="Live: visible on the public Help Center. Pending: enabled for Help Center, but still DRAFT or ARCHIVED so it remains hidden until published. Off: disabled. -: Internal articles and Snippets cannot be shown on Help Center.">
            <InfoCircleOutlined className="cursor-help text-slate-400" />
          </Tooltip>
        </span>
      ),
      key: "helpcenter",
      render: (_, record) => {
        if (record.type !== "PUBLIC_ARTICLE") return <span className="text-slate-500">-</span>;
        if (!record.helpcenterEnabled) return <Tag>Off</Tag>;
        if (record.status !== "PUBLISHED") {
          return (
            <Tooltip title="Enabled for Help Center, but hidden until this article is published">
              <Tag color="orange">Pending</Tag>
            </Tooltip>
          );
        }
        return (
          <a
            href={`/help/${activeWorkspaceId}/${record.id}`}
            target="_blank"
            rel="noopener noreferrer"
            onClick={(e) => e.stopPropagation()}
          >
            <Tag color="green" className="cursor-pointer">
              Live <ExportOutlined className="ml-0.5 text-[10px]" />
            </Tag>
          </a>
        );
      },
    },
    {
      title: "Updated",
      key: "updatedAt",
      render: (_, record) => formatWorkspaceTimestamp(record.updatedAt, timezone, "en-US", { year: "numeric", month: "short", day: "numeric" }),
    },
    ...(onPreviewContent
      ? [
          {
            title: "",
            key: "quickView",
            width: 56,
            align: "right" as const,
            render: (_: unknown, record: ContentSummaryResponse) => (
              <Tooltip title="Quick preview">
                <Button
                  size="small"
                  type="text"
                  icon={<EyeOutlined />}
                  onClick={(e) => {
                    e.stopPropagation();
                    onPreviewContent(record.id);
                  }}
                />
              </Tooltip>
            ),
          },
        ]
      : []),
  ];

  return (
    <Table<ContentSummaryResponse>
      rowKey="id"
      loading={isLoading}
      dataSource={contents}
      rowSelection={{
        selectedRowKeys,
        onChange: (keys) => onSelectionChange(keys as string[]),
      }}
      onRow={(record) => ({
        onClick: (e) => {
          if ((e.target as HTMLElement).closest(".ant-checkbox-wrapper")) return;
          onSelectContent(record.id);
        },
        className: "cursor-pointer",
      })}
      pagination={{
        current: page + 1,
        pageSize,
        total: totalElements,
        showSizeChanger: false,
        onChange: (nextPage) => onPageChange(nextPage - 1),
      }}
      locale={{ emptyText }}
      columns={columns}
      scroll={{ x: "max-content" }}
    />
  );
}
