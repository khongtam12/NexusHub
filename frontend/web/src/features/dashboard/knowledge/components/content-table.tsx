"use client";

import { Table, Tag, type TableColumnsType } from "antd";
import type { ContentResponse } from "@/services/knowledge-content.service";

const TYPE_LABELS: Record<string, string> = {
  PUBLIC_ARTICLE: "Public article",
  INTERNAL_ARTICLE: "Internal article",
  SNIPPET: "Snippet",
};

const STATUS_COLORS: Record<string, string> = {
  DRAFT: "default",
  PUBLISHED: "green",
  ARCHIVED: "red",
};

function formatDate(value?: string | null): string {
  if (!value) return "-";
  return new Date(value).toLocaleDateString("en-US", { year: "numeric", month: "short", day: "numeric" });
}

interface ContentTableProps {
  contents: ContentResponse[];
  isLoading: boolean;
  onSelectContent: (id: string) => void;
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
  page,
  pageSize,
  totalElements,
  onPageChange,
  selectedRowKeys,
  onSelectionChange,
  emptyText = "No content found",
}: ContentTableProps) {
  const columns: TableColumnsType<ContentResponse> = [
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
      title: "Status",
      key: "status",
      render: (_, record) => <Tag color={STATUS_COLORS[record.status]}>{record.status}</Tag>,
    },
    {
      title: "Fin AI",
      key: "finEnabled",
      render: (_, record) => (record.finEnabled ? <Tag color="orange">Enabled</Tag> : "-"),
    },
    {
      title: "Updated",
      key: "updatedAt",
      render: (_, record) => formatDate(record.updatedAt),
    },
  ];

  return (
    <Table<ContentResponse>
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
