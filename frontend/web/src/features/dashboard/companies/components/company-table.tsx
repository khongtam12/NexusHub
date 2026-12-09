"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { Table, Tag, type TableColumnsType } from "antd";
import type { CompanyResponse } from "@/services/company.service";
import type { AttributeDefinitionResponse } from "@/services/attribute-definition.service";
import { Avatar } from "@/components/ui/avatar";

interface CompanyTableProps {
  companies: CompanyResponse[];
  isLoading: boolean;
  onSelectCompany: (id: string) => void;
  page: number;
  pageSize: number;
  totalElements: number;
  onPageChange: (page: number) => void;
  selectedRowKeys?: string[];
  onSelectionChange?: (keys: string[]) => void;
  visibleKeys: string[];
  attributeColumns: AttributeDefinitionResponse[];
}

function renderAttributeValue(value: unknown): string {
  if (value === null || value === undefined || value === "") return "-";
  if (typeof value === "boolean") return value ? "True" : "False";
  return String(value);
}

export function CompanyTable({
  companies,
  isLoading,
  onSelectCompany,
  page,
  pageSize,
  totalElements,
  onPageChange,
  selectedRowKeys,
  onSelectionChange,
  visibleKeys,
  attributeColumns,
}: CompanyTableProps) {
  const timezone = useWorkspaceTimezone();
  const baseColumns: TableColumnsType<CompanyResponse> = [
    {
      title: "Name",
      key: "name",
      render: (_, record) => (
        <div className="flex items-center gap-3">
          <Avatar seed={record.id} name={record.name} size={36} shape="rounded" />
          <span className="text-sm font-semibold text-white">{record.name}</span>
        </div>
      ),
    },
    { title: "Website", dataIndex: "website", key: "website", render: (value?: string) => value || "-" },
    { title: "Company industry", dataIndex: "industry", key: "industry", render: (value?: string) => value || "-" },
    {
      title: "Company size",
      dataIndex: "size",
      key: "size",
      render: (value?: number) => (value != null ? value : "-"),
    },
    {
      title: "Created",
      dataIndex: "createdAt",
      key: "createdAt",
      render: (value: string) =>
        formatWorkspaceTimestamp(value, timezone, "en-US", { month: "short", day: "numeric", year: "numeric" }),
    },
    {
      title: "Tags",
      key: "tags",
      render: (_, record) =>
        record.tags && record.tags.length > 0 ? (
          <div className="flex flex-wrap gap-1">
            {record.tags.map((tag) => (
              <Tag key={tag.id} color={tag.color || undefined}>
                {tag.name}
              </Tag>
            ))}
          </div>
        ) : (
          "-"
        ),
    },
    {
      title: "People",
      key: "contactCount",
      render: (_, record) => record.contactCount ?? 0,
    },
  ];

  const columns: TableColumnsType<CompanyResponse> = [
    baseColumns[0],
    ...baseColumns.slice(1).filter((col) => visibleKeys.includes(String(col.key))),
    ...attributeColumns
      .filter((attr) => visibleKeys.includes(attr.key))
      .map((attr) => ({
        title: attr.label,
        key: attr.key,
        render: (_: unknown, record: CompanyResponse) => renderAttributeValue(record.customAttributes?.[attr.key]),
      })),
  ];

  return (
    <Table<CompanyResponse>
      rowKey="id"
      loading={isLoading}
      dataSource={companies}
      rowSelection={
        onSelectionChange
          ? {
              selectedRowKeys,
              onChange: (keys) => onSelectionChange(keys as string[]),
            }
          : undefined
      }
      onRow={(record) => ({
        onClick: (e) => {
          if ((e.target as HTMLElement).closest(".ant-checkbox-wrapper")) return;
          onSelectCompany(record.id);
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
      locale={{ emptyText: "No companies found" }}
      columns={columns}
      scroll={{ x: "max-content" }}
    />
  );
}
