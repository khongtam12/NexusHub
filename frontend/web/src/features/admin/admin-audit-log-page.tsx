"use client";

import { useCallback, useEffect, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Alert, Button, Card, DatePicker, Input, Select, Table, Tag, Typography } from "antd";
import { ReloadOutlined } from "@ant-design/icons";
import type { TableProps } from "antd";
import dayjs, { type Dayjs } from "dayjs";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminAuditAction,
  type AdminAuditLogResponse,
  type AdminAuditOutcome,
} from "@/services/admin.service";

const { Title, Text } = Typography;
const { RangePicker } = DatePicker;

const PAGE_SIZE = 20;

const ACTION_OPTIONS: { label: string; value: AdminAuditAction }[] = [
  { label: "Tạo admin đầu tiên (bootstrap)", value: "BOOTSTRAP_SUPER_ADMIN" },
  { label: "Tạo tài khoản admin", value: "CREATE_ADMIN_ACCOUNT" },
  { label: "Đổi vai trò hệ thống", value: "CHANGE_SYSTEM_ROLE" },
  { label: "Khoá tài khoản", value: "SUSPEND_USER" },
  { label: "Mở khoá tài khoản", value: "ACTIVATE_USER" },
  { label: "Buộc đăng xuất", value: "FORCE_LOGOUT" },
  { label: "Gửi mã đặt lại mật khẩu", value: "SEND_PASSWORD_RESET" },
  { label: "Truy cập admin bị từ chối", value: "ADMIN_ACCESS_DENIED" },
  { label: "Khoá tenant", value: "SUSPEND_TENANT" },
  { label: "Mở khoá tenant", value: "ACTIVATE_TENANT" },
  { label: "Xoá tenant", value: "DELETE_TENANT" },
  { label: "Khôi phục tenant", value: "RESTORE_TENANT" },
  { label: "Sửa quota tenant", value: "UPDATE_TENANT_QUOTA" },
];

export const ACTION_LABEL: Record<AdminAuditAction, string> = Object.fromEntries(
  ACTION_OPTIONS.map((o) => [o.value, o.label])
) as Record<AdminAuditAction, string>;

export const OUTCOME_LABEL: Record<AdminAuditOutcome, string> = {
  SUCCESS: "Thành công",
  DENIED: "Từ chối",
  FAILED: "Thất bại",
};

export const OUTCOME_COLOR: Record<AdminAuditOutcome, string> = {
  SUCCESS: "green",
  DENIED: "red",
  FAILED: "orange",
};

function formatDate(value: string): string {
  return new Date(value).toLocaleString("vi-VN");
}

function parsePage(raw: string | null): number {
  const n = raw ? Number(raw) : 0;
  return Number.isFinite(n) && n >= 0 ? Math.floor(n) : 0;
}

/**
 * Nhật ký quản trị (F4, docs/admin-frontend-plan.md). Đọc, không có thao tác ghi nào ở đây.
 *
 * `from`/`to` gửi lên backend dưới dạng ISO-8601 đầy đủ (`.toISOString()`), KHÔNG phải
 * "YYYY-MM-DD" trơn — backend khai @DateTimeFormat(iso = ISO.DATE_TIME), gửi thiếu giờ sẽ bị
 * từ chối parse (mục 5.3 của plan). RangePicker chỉ hỏi ngày; quy ước ở đây là lấy trọn ngày
 * đã chọn — startOf('day') cho mốc đầu, endOf('day') cho mốc cuối.
 */
export function AdminAuditLogPage() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const [actorUserId, setActorUserId] = useState(() => searchParams.get("actorUserId") ?? "");
  const [actorInput, setActorInput] = useState(actorUserId);
  const [action, setAction] = useState<AdminAuditAction | undefined>(
    () => (searchParams.get("action") as AdminAuditAction | null) ?? undefined
  );
  const [dateRange, setDateRange] = useState<[Dayjs, Dayjs] | null>(() => {
    const from = searchParams.get("from");
    const to = searchParams.get("to");
    return from && to ? [dayjs(from), dayjs(to)] : null;
  });
  const [page, setPage] = useState(() => parsePage(searchParams.get("page")));

  const [data, setData] = useState<AdminAuditLogResponse[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  // Debounce ô tìm theo actorUserId 400ms, cùng cách làm với admin-users-page.tsx.
  useEffect(() => {
    const handle = setTimeout(() => {
      const trimmed = actorInput.trim();
      setActorUserId((prev) => (prev === trimmed ? prev : trimmed));
      setPage(0);
    }, 400);
    return () => clearTimeout(handle);
  }, [actorInput]);

  const from = dateRange ? dateRange[0].startOf("day").toISOString() : undefined;
  const to = dateRange ? dateRange[1].endOf("day").toISOString() : undefined;

  // Đồng bộ filter/trang vào query string, cùng cách làm với admin-users-page.tsx.
  useEffect(() => {
    const params = new URLSearchParams();
    if (actorUserId) params.set("actorUserId", actorUserId);
    if (action) params.set("action", action);
    if (from) params.set("from", from);
    if (to) params.set("to", to);
    if (page > 0) params.set("page", String(page));
    const qs = params.toString();
    router.replace(`${pathname}${qs ? `?${qs}` : ""}`, { scroll: false });
  }, [actorUserId, action, from, to, page, pathname, router]);

  const loadLogs = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const result = await adminService.listAuditLogs({
        actorUserId: actorUserId || undefined,
        action,
        from,
        to,
        page,
        size: PAGE_SIZE,
      });
      setData(result.content);
      setTotal(result.totalElements);
    } catch (err) {
      console.error("Failed to load admin audit logs", err);
      // Ưu tiên message thật từ backend, giống admin-users-page.tsx (F5.2).
      const message = err instanceof ApiError ? err.message : "Không tải được nhật ký quản trị";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [actorUserId, action, from, to, page]);

  useEffect(() => {
    loadLogs();
  }, [loadLogs]);

  const columns: TableProps<AdminAuditLogResponse>["columns"] = [
    {
      title: "Thời điểm",
      dataIndex: "createdAt",
      key: "createdAt",
      render: (createdAt: string) => formatDate(createdAt),
    },
    {
      title: "Người thực hiện",
      key: "actor",
      render: (_, record) => (
        <div>
          <div>{record.actorEmail || <span className="text-white/40">Ẩn danh (chưa xác thực)</span>}</div>
          {record.actorRole && <Tag className="!mt-1">{record.actorRole}</Tag>}
        </div>
      ),
    },
    {
      title: "Hành động",
      dataIndex: "action",
      key: "action",
      render: (a: AdminAuditAction) => ACTION_LABEL[a] || a,
    },
    {
      title: "Đối tượng",
      key: "target",
      render: (_, record) =>
        record.targetType || record.targetId ? (
          <span>
            {record.targetType}
            {record.targetId ? ` · ${record.targetId}` : ""}
          </span>
        ) : (
          "—"
        ),
    },
    {
      title: "Trước → Sau",
      key: "change",
      render: (_, record) =>
        record.valueBefore || record.valueAfter ? (
          <span>
            {record.valueBefore || "—"} → {record.valueAfter || "—"}
          </span>
        ) : (
          "—"
        ),
    },
    {
      title: "Lý do",
      dataIndex: "reason",
      key: "reason",
      render: (reason: string | null) => reason || "—",
    },
    {
      title: "IP",
      dataIndex: "ipAddress",
      key: "ipAddress",
      render: (ip: string | null) => ip || "—",
    },
    {
      title: "Kết quả",
      dataIndex: "outcome",
      key: "outcome",
      render: (outcome: AdminAuditOutcome) => (
        <Tag color={OUTCOME_COLOR[outcome]}>{OUTCOME_LABEL[outcome]}</Tag>
      ),
    },
  ];

  return (
    <div className="flex flex-col gap-4">
      <Title level={3} className="!mb-0 !text-white">
        Nhật ký quản trị
      </Title>

      <Card>
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex flex-col gap-1">
            <Input
              placeholder="Actor User ID"
              value={actorInput}
              onChange={(e) => setActorInput(e.target.value)}
              allowClear
              className="w-full sm:w-64"
            />
            <Text type="secondary" className="text-xs">
              Lọc theo ID người thực hiện, không phải email
            </Text>
          </div>
          <Select
            placeholder="Loại hành động"
            allowClear
            value={action}
            onChange={(value) => {
              setAction(value);
              setPage(0);
            }}
            options={ACTION_OPTIONS}
            className="w-full sm:w-64"
          />
          <RangePicker
            placeholder={["Từ ngày", "Đến ngày"]}
            value={dateRange}
            onChange={(range) => {
              setDateRange(range && range[0] && range[1] ? [range[0], range[1]] : null);
              setPage(0);
            }}
          />
        </div>
      </Card>

      {loadError ? (
        <Alert
          type="error"
          message="Không tải được nhật ký quản trị"
          description={loadError}
          showIcon
          action={
            <Button size="small" icon={<ReloadOutlined />} onClick={loadLogs}>
              Thử lại
            </Button>
          }
        />
      ) : (
        <Card>
          <Table<AdminAuditLogResponse>
            rowKey="id"
            loading={loading}
            columns={columns}
            dataSource={data}
            scroll={{ x: true }}
            locale={{ emptyText: "Chưa có nhật ký nào khớp bộ lọc" }}
            // Dòng bị từ chối/thất bại nổi bật hơn — đây là thông tin đáng giá hơn cả thao
            // tác hợp lệ (xem AdminAuditService: ghi audit cả khi bị từ chối quyền).
            rowClassName={(record) => (record.outcome !== "SUCCESS" ? "bg-red-500/5" : "")}
            pagination={{
              current: page + 1,
              pageSize: PAGE_SIZE,
              total,
              showSizeChanger: false,
              onChange: (newPage) => setPage(newPage - 1),
            }}
          />
        </Card>
      )}
    </div>
  );
}
