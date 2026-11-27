"use client";

import { Empty, Table } from "antd";
import type { TableProps } from "antd";
import { ArrowRight, Check, Copy, RefreshCw } from "lucide-react";
import type { TraceLookupItem } from "@/services/admin-ai-evaluation.service";
import { formatDateTime, formatDuration, TURN_STATUS_META } from "../ai-ops-utils";

interface RecentTurnsTableProps {
  turns: TraceLookupItem[];
  loading: boolean;
  isFilteredSearch: boolean;
  selectedTraceId: string;
  copiedKey: string | null;
  onRefresh: () => void;
  onCopy: (e: React.MouseEvent, key: string, value: string, label: string) => void;
  onSelectTrace: (traceId: string, tenantId: string) => void;
}

export function RecentTurnsTable({
  turns,
  loading,
  isFilteredSearch,
  selectedTraceId,
  copiedKey,
  onRefresh,
  onCopy,
  onSelectTrace,
}: RecentTurnsTableProps) {
  const columns: TableProps<TraceLookupItem>["columns"] = [
    {
      title: "Thời điểm",
      dataIndex: "started_at",
      key: "started_at",
      className: "whitespace-nowrap",
      width: 170,
      render: (val?: string) => (
        <span className="text-xs tabular-nums text-[#9BA3B2]">{formatDateTime(val)}</span>
      ),
    },
    {
      title: "Conversation ID",
      dataIndex: "conversation_id",
      key: "conversation_id",
      className: "whitespace-nowrap",
      render: (val: string, record) => (
        <div className="inline-flex items-center gap-1.5">
          <span className="font-mono text-xs text-[#D1D7E0]">{val}</span>
          <button
            type="button"
            title="Sao chép Conversation ID"
            onClick={(e) => onCopy(e, `conv-${record.turn_id}`, val, "Conversation ID")}
            className="rounded p-0.5 text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
          >
            {copiedKey === `conv-${record.turn_id}` ? (
              <Check className="h-3 w-3 text-emerald-400" />
            ) : (
              <Copy className="h-3 w-3" />
            )}
          </button>
        </div>
      ),
    },
    {
      title: "Trace ID",
      dataIndex: "trace_id",
      key: "trace_id",
      className: "whitespace-nowrap",
      render: (val: string | null | undefined, record) =>
        val ? (
          <div className="inline-flex items-center gap-1.5">
            <span className="font-mono text-xs text-[#9BA3B2]">{val.slice(0, 12)}...</span>
            <button
              type="button"
              title="Sao chép Trace ID"
              onClick={(e) => onCopy(e, `trace-${record.turn_id}`, val, "Trace ID")}
              className="rounded p-0.5 text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
            >
              {copiedKey === `trace-${record.turn_id}` ? (
                <Check className="h-3 w-3 text-emerald-400" />
              ) : (
                <Copy className="h-3 w-3" />
              )}
            </button>
          </div>
        ) : (
          <span className="text-xs text-[#6B7280]">—</span>
        ),
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      className: "whitespace-nowrap",
      width: 156,
      render: (status: string) => {
        const meta = TURN_STATUS_META[status] ?? {
          label: status,
          dot: "bg-[#6B7280]",
          text: "text-[#9BA3B2]",
        };
        return (
          <span className={`inline-flex items-center gap-1.5 text-xs ${meta.text}`}>
            <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Độ trễ",
      dataIndex: "duration_ms",
      key: "duration_ms",
      className: "whitespace-nowrap",
      width: 100,
      render: (ms?: number) => (
        <span className="text-xs tabular-nums text-[#9BA3B2]">{formatDuration(ms)}</span>
      ),
    },
    {
      title: "",
      key: "actions",
      width: 120,
      align: "right",
      className: "whitespace-nowrap",
      render: (_: unknown, record) => (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onSelectTrace(record.trace_id, record.tenant_id);
          }}
          className="inline-flex items-center gap-1 rounded-md px-2 py-1 text-xs font-medium text-[#9BA3B2] transition hover:bg-white/[0.06] hover:text-[#F5F6F8]"
        >
          {selectedTraceId === record.trace_id ? "Đang xem" : "Xem trace"}
          <ArrowRight className="h-3.5 w-3.5" />
        </button>
      ),
    },
  ];

  return (
    <section className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/[0.06] px-5 py-3.5">
        <div className="flex items-center gap-2">
          <h2 className="text-sm font-semibold text-[#F5F6F8]">
            {isFilteredSearch ? "Kết quả tra cứu lượt xử lý" : "Lượt xử lý AI gần đây"}
          </h2>
          <span className="rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-xs text-[#9BA3B2]">
            {turns.length} lượt
          </span>
        </div>

        <button
          type="button"
          onClick={onRefresh}
          disabled={loading}
          className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-2.5 py-1.5 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05] disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          Làm mới
        </button>
      </div>

      <Table<TraceLookupItem>
        rowKey="turn_id"
        loading={loading}
        size="small"
        dataSource={turns}
        columns={columns}
        scroll={{ x: "max-content" }}
        pagination={{ pageSize: 10, showSizeChanger: false }}
        locale={{
          emptyText: (
            <Empty
              image={Empty.PRESENTED_IMAGE_SIMPLE}
              description={
                <span className="text-xs text-[#6B7280]">
                  Chưa có lượt xử lý AI nào cho phạm vi đã chọn
                </span>
              }
            />
          ),
        }}
        rowClassName={(record) =>
          selectedTraceId === record.trace_id
            ? "group cursor-pointer bg-white/[0.05]"
            : "group cursor-pointer"
        }
        onRow={(record) => ({
          onClick: () => onSelectTrace(record.trace_id, record.tenant_id),
        })}
      />
    </section>
  );
}

