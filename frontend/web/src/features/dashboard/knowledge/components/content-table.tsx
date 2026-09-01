"use client";

import { Table, Tag, Tooltip, type TableColumnsType } from "antd";
import { EditOutlined, ExportOutlined, FilePdfOutlined, GithubOutlined, GlobalOutlined, InfoCircleOutlined } from "@ant-design/icons";
import type { ContentSummaryResponse } from "@/services/knowledge-content.service";
import type { ConnectorKind } from "@/services/knowledge-source.service";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { serverTime } from "@/lib/datetime";

const TYPE_LABELS: Record<string, string> = {
  PUBLIC_ARTICLE: "Public article",
  INTERNAL_ARTICLE: "Internal article",
  SNIPPET: "Snippet",
};

// Giai đoạn B6 (knowledge-b6-source-origin-ui-plan-v0.1.md, D1) -- cùng
// icon/nhãn đã dùng ở manage-sources-page.tsx/create-source-modal.tsx, để 1
// connector trông giống nhau ở MỌI nơi trong Knowledge, không phải mỗi
// trang tự vẽ 1 kiểu.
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

function formatDate(value?: string | null): string {
  const parsed = serverTime(value);
  // `.toDate()` để dùng lại đúng Intl formatting sẵn có -- serverTime() đã lo
  // phần quy đổi UTC -> giờ trình duyệt, tránh lỗi lùi 7 giờ (container chạy
  // UTC) từng khiến ngày hiển thị lệch hẳn 1 ngày gần mốc nửa đêm.
  return parsed ? parsed.toDate().toLocaleDateString("en-US", { year: "numeric", month: "short", day: "numeric" }) : "-";
}

interface ContentTableProps {
  contents: ContentSummaryResponse[];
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
      // Giai đoạn B6 (D1) -- trước đây content import từ Website/PDF/GitHub
      // hiện y hệt nhau trong bảng, không cách nào phân biệt nguồn gốc.
      // connectorKind null (viết tay/AI gợi ý) hiện gạch ngang, không icon.
      title: (
        <span className="inline-flex items-center gap-1">
          Source
          <Tooltip title="Bài này được tạo thủ công/AI gợi ý hay import từ 1 nguồn kết nối (Website/PDF/GitHub). Click vào để xem source gốc.">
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
          <Tooltip title="Trạng thái xuất bản của BÀI VIẾT này (khác trạng thái đồng bộ của nguồn). DRAFT: mới tạo/mới sửa, chưa ai duyệt, chưa được dùng để trả lời khách. PUBLISHED: đã xuất bản — chỉ khi đó bài mới được lập chỉ mục (Qdrant/OpenSearch) nếu Fin AI/Copilot đang bật. ARCHIVED: đã ngừng dùng.">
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
          <Tooltip title="Live: đang hiển thị công khai trên trang Help Center. Pending: đã bật cờ nhưng bài còn DRAFT/ARCHIVED nên KHÔNG hiện cho tới khi Publish (nguyên nhân phổ biến nhất khi tưởng đã bật mà không thấy trên trang public). Off: chưa bật. -: loại bài này (Internal/Snippet) không áp dụng được lên Help Center.">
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
            <Tooltip title="Đã bật nhưng bài chưa Publish nên chưa hiện công khai">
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
      render: (_, record) => formatDate(record.updatedAt),
    },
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
