"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { Table, Tag, type TableColumnsType } from "antd";
import type { ContactResponse } from "@/services/contact.service";
import type { AttributeDefinitionResponse } from "@/services/attribute-definition.service";
import { Avatar } from "@/components/ui/avatar";
import { useWorkspaceSettings } from "@/hooks/use-workspace-settings";
import { ContactStatusBadge } from "./contact-status-badge";
import { ContactTypeBadge } from "./contact-type-badge";

const CHANNEL_LABELS: Record<string, string> = {
  WEB_WIDGET: "Web widget",
  TELEGRAM: "Telegram",
  FB_MESSENGER: "Messenger",
  INSTAGRAM: "Instagram",
  ZALO: "Zalo",
  ZALO_BOT: "Zalo Bot",
  EMAIL: "Email",
};

interface ContactTableProps {
  contacts: ContactResponse[];
  isLoading: boolean;
  onSelectContact: (id: string) => void;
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

export function ContactTable({
  contacts,
  isLoading,
  onSelectContact,
  page,
  pageSize,
  totalElements,
  onPageChange,
  selectedRowKeys,
  onSelectionChange,
  visibleKeys,
  attributeColumns,
}: ContactTableProps) {
  const timezone = useWorkspaceTimezone();
  const { enableCompanies } = useWorkspaceSettings();
  const baseColumns: TableColumnsType<ContactResponse> = [
    {
      title: "Name",
      key: "name",
      render: (_, record) => {
        const displayName = record.name?.trim() || record.email?.trim() || record.phone?.trim() || "Unnamed contact";
        return (
          <div className="flex items-center gap-3">
            <Avatar seed={record.id} name={displayName} src={record.avatarUrl} size={36} />
            <span className="text-sm font-semibold text-white">{displayName}</span>
          </div>
        );
      },
    },
    { title: "Email", dataIndex: "email", key: "email", render: (value?: string) => value || "-" },
    { title: "Phone", dataIndex: "phone", key: "phone", render: (value?: string) => value || "-" },
    { title: "Company", dataIndex: "companyName", key: "company", render: (value?: string) => value || "-" },
    { title: "Type", key: "type", render: (_, record) => <ContactTypeBadge type={record.type} /> },
    { title: "Status", key: "status", render: (_, record) => <ContactStatusBadge status={record.status} /> },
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
      title: "Channels",
      key: "channels",
      render: (_, record) =>
        record.channels && record.channels.length > 0
          ? record.channels.map((c) => CHANNEL_LABELS[c.channelType] || c.channelType).join(", ")
          : "-",
    },
    {
      title: "Email subscribed",
      key: "emailSubscribed",
      render: (_, record) => (record.emailSubscribed ? "Yes" : "No"),
    },
    {
      title: "Last activity",
      key: "lastActivityAt",
      render: (_, record) => formatWorkspaceTimestamp(record.lastActivityAt, timezone, "en-US", { year: "numeric", month: "numeric", day: "numeric" }),
    },
    {
      title: "Created",
      key: "createdAt",
      render: (_, record) => formatWorkspaceTimestamp(record.createdAt, timezone, "en-US", { year: "numeric", month: "numeric", day: "numeric" }),
    },
  ];

  const columns: TableColumnsType<ContactResponse> = [
    baseColumns[0],
    ...baseColumns
      .slice(1)
      .filter((col) => visibleKeys.includes(String(col.key)) && (enableCompanies || col.key !== "company")),
    ...attributeColumns
      .filter((attr) => visibleKeys.includes(attr.key))
      .map((attr) => ({
        title: attr.label,
        key: attr.key,
        render: (_: unknown, record: ContactResponse) => renderAttributeValue(record.customAttributes?.[attr.key]),
      })),
  ];

  return (
    <Table<ContactResponse>
      rowKey="id"
      loading={isLoading}
      dataSource={contacts}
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
          onSelectContact(record.id);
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
      locale={{ emptyText: "No contacts found" }}
      columns={columns}
      scroll={{ x: "max-content" }}
    />
  );
}
