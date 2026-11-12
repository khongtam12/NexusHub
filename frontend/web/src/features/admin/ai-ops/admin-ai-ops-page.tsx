"use client";

import { useEffect, useState } from "react";
import {
  Card,
  Input,
  Button,
  Table,
  Tag,
  Select,
  Typography,
  Descriptions,
  Row,
  Col,
  Alert,
  Segmented,
  Space,
} from "antd";
import {
  SearchOutlined,
  SyncOutlined,
  ThunderboltOutlined,
  EyeOutlined,
  MessageOutlined,
} from "@ant-design/icons";
import { toast } from "sonner";
import {
  adminAiEvaluationService,
  type TraceLookupItem,
} from "@/services/admin-ai-evaluation.service";
import { adminTenantService, type AdminTenantResponse } from "@/services/admin-tenant.service";
import { ApiError } from "@/services/api";

const { Title, Text } = Typography;

export function AdminAiOpsPage() {
  const [tenants, setTenants] = useState<AdminTenantResponse[]>([]);
  const [loadingTenants, setLoadingTenants] = useState(false);
  const [tenantId, setTenantId] = useState<string>("");

  const [resyncing, setResyncing] = useState(false);

  // Trace Lookup state
  const [searchMode, setSearchMode] = useState<"conversation" | "message" | "trace">("conversation");
  const [searchInput, setSearchInput] = useState("");
  const [searching, setSearching] = useState(false);
  const [traceLookupResults, setTraceLookupResults] = useState<TraceLookupItem[]>([]);
  const [selectedTraceId, setSelectedTraceId] = useState<string>("");
  const [traceSpans, setTraceSpans] = useState<any[]>([]);
  const [traceError, setTraceError] = useState<string | null>(null);

  useEffect(() => {
    setLoadingTenants(true);
    adminTenantService
      .search({ size: 100 })
      .then((page: any) => {
        setTenants(page.content);
        if (page.content[0]) {
          setTenantId(page.content[0].id);
        }
      })
      .catch((err: unknown) => {
        console.error("Failed to load tenants", err);
      })
      .finally(() => {
        setLoadingTenants(false);
      });
  }, []);

  const handleResync = async () => {
    if (!tenantId) return;
    try {
      setResyncing(true);
      await adminAiEvaluationService.triggerKnowledgeResync(tenantId);
      toast.success("Đã kích hoạt đồng bộ lại tri thức cho Workspace thành công!");
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Đồng bộ thất bại, thử lại");
    } finally {
      setResyncing(false);
    }
  };

  const handleSearch = async () => {
    const query = searchInput.trim();
    if (!query) {
      toast.error("Vui lòng nhập ID để tra cứu");
      return;
    }

    if (searchMode === "trace") {
      fetchTraceDetails(query);
      return;
    }

    try {
      setSearching(true);
      setTraceError(null);
      setTraceSpans([]);
      const results = await adminAiEvaluationService.lookupTraces({
        tenantId: tenantId || undefined,
        conversationId: searchMode === "conversation" ? query : undefined,
        messageId: searchMode === "message" ? query : undefined,
      });
      setTraceLookupResults(results);
      if (!results.length) {
        setTraceError(`Không tìm thấy lượt chat nào của AI Fin Agent khớp với ${searchMode === "conversation" ? "Conversation ID" : "Message ID"} này.`);
      }
    } catch (err) {
      setTraceLookupResults([]);
      setTraceError(err instanceof ApiError ? err.message : "Lỗi tra cứu");
    } finally {
      setSearching(false);
    }
  };

  const fetchTraceDetails = async (targetTraceId: string) => {
    if (!targetTraceId) return;
    try {
      setSearching(true);
      setTraceError(null);
      setSelectedTraceId(targetTraceId);
      const spans = await adminAiEvaluationService.getTraceDetails(tenantId || undefined, targetTraceId);
      setTraceSpans(spans);
      if (!spans.length) {
        setTraceError("Không tìm thấy span nào cho Trace ID này.");
      }
    } catch (err) {
      setTraceSpans([]);
      setTraceError(err instanceof ApiError ? err.message : "Không tải được trace");
    } finally {
      setSearching(false);
    }
  };

  const currentTenant = tenants.find((t) => t.id === tenantId);

  return (
    <div className="flex flex-col gap-5">
      <header className="flex flex-wrap items-center justify-between gap-4 border-b border-[#27303D] pb-4">
        <div>
          <Title level={3} className="!mb-1 !text-white flex items-center gap-2">
            <ThunderboltOutlined className="text-amber-400" />
            Vận hành AI & Giám sát Tri thức (AI Ops)
          </Title>
          <Text className="text-slate-400">
            Kích hoạt re-indexing tri thức cho tenant và tra cứu ngược vết xử lý AI từ Conversation ID / Message ID.
          </Text>
        </div>

        <div className="flex items-center gap-2">
          <span className="text-sm text-slate-300">Workspace mục tiêu:</span>
          <Select
            showSearch
            optionFilterProp="label"
            loading={loadingTenants}
            value={tenantId}
            onChange={(val) => {
              setTenantId(val);
              setTraceLookupResults([]);
              setTraceSpans([]);
              setTraceError(null);
            }}
            placeholder="Chọn Workspace"
            className="w-72"
            options={[
              { value: "", label: "🔍 Tất cả Workspace (Tìm kiếm toàn cục)" },
              ...tenants.map((t) => ({ value: t.id, label: `${t.name} (${t.slug})` })),
            ]}
          />
        </div>
      </header>

      {/* Overview Cards */}
      <Row gutter={[16, 16]}>
        <Col xs={24} md={10}>
          <Card title="Đồng bộ Cơ sở tri thức (Knowledge Sync & Pipeline)">
            <div className="flex flex-col gap-3">
              <Descriptions size="small" column={1} bordered>
                <Descriptions.Item label="Workspace hiện tại">
                  {currentTenant ? <b>{currentTenant.name}</b> : "Chưa chọn"}
                </Descriptions.Item>
                <Descriptions.Item label="Chế độ hoạt động">
                  <Tag color="cyan">{currentTenant?.activeMode || "RAG_MODE"}</Tag>
                </Descriptions.Item>
                <Descriptions.Item label="Giới hạn KB">
                  {currentTenant?.maxKbSizeMb ? `${currentTenant.maxKbSizeMb} MB` : "Không giới hạn"}
                </Descriptions.Item>
              </Descriptions>

              <div className="mt-2 flex items-center justify-between rounded-lg bg-white/[0.03] p-3 border border-white/10">
                <div className="text-xs text-slate-300">
                  <p className="font-semibold text-white">Buộc đồng bộ lại (Trigger Knowledge Resync)</p>
                  <p className="text-slate-400">
                    Chạy lại luồng chunking, embedding và re-index toàn bộ tài liệu active vào Vector DB.
                  </p>
                </div>
                <Button
                  icon={<SyncOutlined spin={resyncing} />}
                  type="primary"
                  loading={resyncing}
                  disabled={!tenantId}
                  onClick={handleResync}
                >
                  Đồng bộ ngay
                </Button>
              </div>
            </div>
          </Card>
        </Col>

        <Col xs={24} md={14}>
          <Card title="Tra cứu Trace kiểm toán (Trace Explorer & Reverse Lookup)">
            <div className="flex flex-col gap-3">
              <Text className="text-xs text-slate-400">
                Khách hàng không cần biết Trace ID. Bạn có thể tra cứu nhanh qua <b>Mã cuộc hội thoại (Conversation ID)</b> hoặc <b>Mã tin nhắn (Message ID)</b> để trích xuất các lượt xử lý tương ứng.
              </Text>

              <Segmented
                value={searchMode}
                onChange={(val) => {
                  setSearchMode(val as any);
                  setTraceLookupResults([]);
                  setTraceError(null);
                }}
                options={[
                  { label: "Tìm qua Conversation ID", value: "conversation", icon: <MessageOutlined /> },
                  { label: "Tìm qua Message ID", value: "message" },
                  { label: "Tìm trực tiếp bằng Trace ID", value: "trace" },
                ]}
              />

              <div className="flex gap-2">
                <Input
                  placeholder={
                    searchMode === "conversation"
                      ? "Nhập Conversation ID (VD: conv-12345)..."
                      : searchMode === "message"
                        ? "Nhập Inbound / Outbound Message ID..."
                        : "Nhập UUID Trace ID..."
                  }
                  value={searchInput}
                  onChange={(e) => setSearchInput(e.target.value)}
                  onPressEnter={handleSearch}
                />
                <Button
                  icon={<SearchOutlined />}
                  type="primary"
                  loading={searching}
                  onClick={handleSearch}
                >
                  Tra cứu
                </Button>
              </div>

              {traceError && <Alert type="warning" showIcon message={traceError} />}
            </div>
          </Card>
        </Col>
      </Row>

      {/* Conversation / Message Lookup Results */}
      {traceLookupResults.length > 0 && (
        <Card title={`Kết quả tìm kiếm lượt chat (${traceLookupResults.length} lượt)`}>
          <Table
            rowKey="turn_id"
            size="small"
            dataSource={traceLookupResults}
            pagination={{ pageSize: 5 }}
            columns={[
              {
                title: "Thời điểm",
                dataIndex: "started_at",
                key: "started_at",
                width: 150,
                render: (val: string) => (val ? new Date(val).toLocaleString("vi-VN") : "—"),
              },
              {
                title: "Câu hỏi người dùng (Input Text)",
                dataIndex: "input_text",
                key: "input_text",
                render: (val: string) => (
                  <span className="font-mono text-xs text-slate-200 line-clamp-2">{val || "—"}</span>
                ),
              },
              {
                title: "Trạng thái",
                dataIndex: "status",
                key: "status",
                width: 140,
                render: (status: string) => {
                  const color =
                    status === "DONE"
                      ? "success"
                      : status === "HANDOFF_PENDING"
                        ? "warning"
                        : status === "FAILED"
                          ? "error"
                          : "default";
                  return <Tag color={color}>{status}</Tag>;
                },
              },
              {
                title: "Độ trễ",
                dataIndex: "duration_ms",
                key: "duration_ms",
                width: 100,
                render: (ms?: number) => (ms != null ? `${ms} ms` : "—"),
              },
              {
                title: "Thao tác",
                key: "actions",
                width: 130,
                render: (_, record) => (
                  <Button
                    size="small"
                    type="primary"
                    ghost
                    icon={<EyeOutlined />}
                    onClick={() => fetchTraceDetails(record.trace_id)}
                  >
                    Xem Trace
                  </Button>
                ),
              },
            ]}
          />
        </Card>
      )}

      {/* Trace Details Table */}
      {traceSpans.length > 0 && (
        <Card
          title={
            <div className="flex items-center justify-between">
              <span>Chi tiết chuỗi Span thực thi (Trace: {selectedTraceId})</span>
              <Tag color="purple">{traceSpans.length} Spans</Tag>
            </div>
          }
        >
          <Table
            rowKey="id"
            size="small"
            dataSource={traceSpans}
            pagination={false}
            columns={[
              {
                title: "Loại bước (Span Type)",
                dataIndex: "span_type",
                key: "span_type",
                render: (val: string) => <Tag color="blue">{val}</Tag>,
              },
              {
                title: "Mô hình / Provider",
                key: "model",
                render: (_, record: any) =>
                  record.model_used ? `${record.provider_used || ""} / ${record.model_used}` : "—",
              },
              {
                title: "Độ trễ (Latency)",
                dataIndex: "latency_ms",
                key: "latency_ms",
                render: (val?: number) => (val != null ? `${val} ms` : "—"),
              },
              {
                title: "Tokens (In / Out)",
                key: "tokens",
                render: (_, r: any) =>
                  r.input_tokens != null ? `${r.input_tokens} / ${r.output_tokens}` : "—",
              },
              {
                title: "Thời điểm",
                dataIndex: "started_at",
                key: "started_at",
                render: (val: string) => (val ? new Date(val).toLocaleTimeString("vi-VN") : "—"),
              },
            ]}
            expandable={{
              expandedRowRender: (record: any) => (
                <div className="grid grid-cols-2 gap-3 p-2 bg-black/40 rounded">
                  <div>
                    <span className="text-xs font-semibold text-slate-300 block mb-1">Đầu vào (Input Summary):</span>
                    <pre className="text-[11px] overflow-auto max-h-48 text-sky-300 font-mono">
                      {JSON.stringify(record.input_summary, null, 2)}
                    </pre>
                  </div>
                  <div>
                    <span className="text-xs font-semibold text-slate-300 block mb-1">Đầu ra (Output Summary):</span>
                    <pre className="text-[11px] overflow-auto max-h-48 text-emerald-300 font-mono">
                      {JSON.stringify(record.output_summary, null, 2)}
                    </pre>
                  </div>
                </div>
              ),
            }}
          />
        </Card>
      )}
    </div>
  );
}
