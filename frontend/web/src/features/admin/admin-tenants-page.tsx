"use client";

import { useCallback, useEffect, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Alert, Button, Card, Input, Select, Table, Tag, Typography } from "antd";
import { ReloadOutlined } from "@ant-design/icons";
import type { TableProps } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminTenantService,
  type AdminTenantResponse,
  type TenantStatus,
} from "@/services/admin-tenant.service";

const { Title } = Typography;

const PAGE_SIZE = 20;

const STATUS_OPTIONS: { label: string; value: TenantStatus }[] = [
  { label: "Đang hoạt động", value: "ACTIVE" },
  { label: "Đã khoá", value: "SUSPENDED" },
  { label: "Hết hạn dùng thử", value: "TRIAL_EXPIRED" },
  { label: "Đang chờ xoá", value: "DELETING" },
  { label: "Đã xoá", value: "DELETED" },
];

const STATUS_LABEL: Record<TenantStatus, string> = {
  ACTIVE: "Đang hoạt động",
  SUSPENDED: "Đã khoá",
  TRIAL_EXPIRED: "Hết hạn dùng thử",
  DELETING: "Đang chờ xoá",
  DELETED: "Đã xoá",
};

const STATUS_COLOR: Record<TenantStatus, string> = {
  ACTIVE: "green",
  SUSPENDED: "red",
  TRIAL_EXPIRED: "orange",
  DELETING: "volcano",
  DELETED: "default",
};

function parsePage(raw: string | null): number {
  const n = raw ? Number(raw) : 0;
  return Number.isFinite(n) && n >= 0 ? Math.floor(n) : 0;
}

/**
 * Danh sách tenant (P2 frontend). Cùng cấu trúc với admin-users-page.tsx: phân trang phía
 * server, tìm theo tên/slug, lọc theo trạng thái, đồng bộ vào query string.
 *
 * Không có thao tác nào ở trang này — bấm vào một dòng để sang trang chi tiết
 * (/admin/tenants/[tenantId]), nơi các thao tác khoá/mở khoá/xoá/khôi phục thực hiện.
 */
export function AdminTenantsPage() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const [query, setQuery] = useState(() => searchParams.get("query") ?? "");
  const [searchInput, setSearchInput] = useState(query);
  const [status, setStatus] = useState<TenantStatus | undefined>(
    () => (searchParams.get("status") as TenantStatus | null) ?? undefined
  );
  const [page, setPage] = useState(() => parsePage(searchParams.get("page")));

  const [data, setData] = useState<AdminTenantResponse[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  useEffect(() => {
    const handle = setTimeout(() => {
      const trimmed = searchInput.trim();
      setQuery((prev) => (prev === trimmed ? prev : trimmed));
      setPage(0);
    }, 400);
    return () => clearTimeout(handle);
  }, [searchInput]);

  useEffect(() => {
    const params = new URLSearchParams();
    if (query) params.set("query", query);
    if (status) params.set("status", status);
    if (page > 0) params.set("page", String(page));
    const qs = params.toString();
    router.replace(`${pathname}${qs ? `?${qs}` : ""}`, { scroll: false });
  }, [query, status, page, pathname, router]);

  const loadTenants = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const result = await adminTenantService.search({
        query: query || undefined,
        status,
        page,
        size: PAGE_SIZE,
      });
      setData(result.content);
      setTotal(result.totalElements);
    } catch (err) {
      console.error("Failed to load admin tenants", err);
      const message = err instanceof ApiError ? err.message : "Không tải được danh sách tenant";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [query, status, page]);

  useEffect(() => {
    loadTenants();
  }, [loadTenants]);

  const columns: TableProps<AdminTenantResponse>["columns"] = [
    {
      title: "Tên",
      dataIndex: "name",
      key: "name",
    },
    {
      title: "Slug",
      dataIndex: "slug",
      key: "slug",
    },
    {
      title: "App ID",
      dataIndex: "appId",
      key: "appId",
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      render: (status: TenantStatus) => <Tag color={STATUS_COLOR[status]}>{STATUS_LABEL[status]}</Tag>,
    },
    {
      title: "Chế độ hoạt động",
      dataIndex: "activeMode",
      key: "activeMode",
    },
    {
      title: "Ngày tạo",
      dataIndex: "createdAt",
      key: "createdAt",
      render: (createdAt: string | null) =>
        // Tenant tạo trước Phase 1 (backend) chưa có createdAt — dấu gạch, không "Invalid Date".
        createdAt ? new Date(createdAt).toLocaleString("vi-VN") : "—",
    },
  ];

  return (
    <div className="flex flex-col gap-4">
      <Title level={3} className="!mb-0 !text-white">
        Tenant
      </Title>

      <Card>
        <div className="flex flex-wrap items-center gap-3">
          <Input.Search
            placeholder="Tìm theo tên hoặc slug"
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            allowClear
            className="w-full sm:w-72"
          />
          <Select
            placeholder="Trạng thái"
            allowClear
            value={status}
            onChange={(value) => {
              setStatus(value);
              setPage(0);
            }}
            options={STATUS_OPTIONS}
            className="w-full sm:w-56"
          />
        </div>
      </Card>

      {loadError ? (
        <Alert
          type="error"
          message="Không tải được danh sách tenant"
          description={loadError}
          showIcon
          action={
            <Button size="small" icon={<ReloadOutlined />} onClick={loadTenants}>
              Thử lại
            </Button>
          }
        />
      ) : (
        <Card>
          <Table<AdminTenantResponse>
            rowKey="id"
            loading={loading}
            columns={columns}
            dataSource={data}
            locale={{ emptyText: "Không có tenant nào khớp bộ lọc" }}
            onRow={(record) => ({
              onClick: () => router.push(`/admin/tenants/${record.id}`),
              className: "cursor-pointer",
            })}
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
