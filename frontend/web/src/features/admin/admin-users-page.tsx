"use client";

import { useCallback, useEffect, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Alert, Button, Card, Input, Select, Table, Tag, Typography } from "antd";
import { PlusOutlined, ReloadOutlined } from "@ant-design/icons";
import type { TableProps } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { useAdminRole } from "@/hooks/use-admin-role";
import { CreateAdminAccountModal } from "@/components/admin/create-admin-account-modal";
import {
  adminService,
  type AdminUserResponse,
  type SystemRole,
  type UserStatus,
} from "@/services/admin.service";

const { Title } = Typography;

const PAGE_SIZE = 20;

const STATUS_OPTIONS: { label: string; value: UserStatus }[] = [
  { label: "Đang hoạt động", value: "ACTIVE" },
  { label: "Đã khoá", value: "SUSPENDED" },
  { label: "Chờ xác minh", value: "PENDING_VERIFICATION" },
];

const STATUS_LABEL: Record<UserStatus, string> = {
  ACTIVE: "Đang hoạt động",
  SUSPENDED: "Đã khoá",
  PENDING_VERIFICATION: "Chờ xác minh",
};

const STATUS_COLOR: Record<UserStatus, string> = {
  ACTIVE: "green",
  SUSPENDED: "red",
  PENDING_VERIFICATION: "orange",
};

const ROLE_OPTIONS: { label: string; value: SystemRole }[] = [
  { label: "USER", value: "USER" },
  { label: "SUPPORT_ADMIN", value: "SUPPORT_ADMIN" },
  { label: "SUPER_ADMIN", value: "SUPER_ADMIN" },
];

const ROLE_COLOR: Record<SystemRole, string> = {
  SUPER_ADMIN: "gold",
  SUPPORT_ADMIN: "blue",
  USER: "default",
};

function parsePage(raw: string | null): number {
  const n = raw ? Number(raw) : 0;
  return Number.isFinite(n) && n >= 0 ? Math.floor(n) : 0;
}

/**
 * Danh sách người dùng (F2, docs/admin-frontend-plan.md). Phân trang phía server, tìm kiếm
 * theo email/tên, lọc theo trạng thái và vai trò hệ thống — toàn bộ trạng thái này đồng bộ
 * vào query string để tải lại trang không mất bộ lọc (mục 3).
 *
 * Không có thao tác nào ở trang này (đổi vai trò, khoá, buộc đăng xuất) — bấm vào một dòng để
 * sang trang chi tiết (F3, /admin/users/[userId]), nơi các thao tác đó thực hiện.
 */
export function AdminUsersPage() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const { isSuperAdmin } = useAdminRole();
  const [createOpen, setCreateOpen] = useState(false);

  // Khởi tạo từ URL một lần duy nhất — sau đó URL chỉ là bản phản chiếu của state, không đọc
  // lại searchParams theo từng render để tránh state và URL giành quyền ghi lẫn nhau.
  const [query, setQuery] = useState(() => searchParams.get("query") ?? "");
  const [searchInput, setSearchInput] = useState(query);
  const [status, setStatus] = useState<UserStatus | undefined>(
    () => (searchParams.get("status") as UserStatus | null) ?? undefined
  );
  const [systemRole, setSystemRole] = useState<SystemRole | undefined>(
    () => (searchParams.get("systemRole") as SystemRole | null) ?? undefined
  );
  const [page, setPage] = useState(() => parsePage(searchParams.get("page")));

  const [data, setData] = useState<AdminUserResponse[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  // Debounce ô tìm kiếm 400ms trước khi áp thành filter thật — gõ xong mới gọi API, không
  // gọi theo từng phím.
  useEffect(() => {
    const handle = setTimeout(() => {
      const trimmed = searchInput.trim();
      setQuery((prev) => (prev === trimmed ? prev : trimmed));
      setPage(0);
    }, 400);
    return () => clearTimeout(handle);
  }, [searchInput]);

  // Đồng bộ filter/trang hiện tại vào query string (F2 mục 3).
  useEffect(() => {
    const params = new URLSearchParams();
    if (query) params.set("query", query);
    if (status) params.set("status", status);
    if (systemRole) params.set("systemRole", systemRole);
    if (page > 0) params.set("page", String(page));
    const qs = params.toString();
    router.replace(`${pathname}${qs ? `?${qs}` : ""}`, { scroll: false });
  }, [query, status, systemRole, page, pathname, router]);

  const loadUsers = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const result = await adminService.listUsers({
        query: query || undefined,
        status,
        systemRole,
        page,
        size: PAGE_SIZE,
      });
      setData(result.content);
      setTotal(result.totalElements);
    } catch (err) {
      console.error("Failed to load admin users", err);
      // Ưu tiên message thật từ backend, chỉ rơi về câu chung khi lỗi không phải từ API
      // (mất mạng, timeout...) — thống nhất cách làm với admin-user-detail-page.tsx (F5.2).
      const message = err instanceof ApiError ? err.message : "Không tải được danh sách người dùng";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [query, status, systemRole, page]);

  useEffect(() => {
    loadUsers();
  }, [loadUsers]);

  const columns: TableProps<AdminUserResponse>["columns"] = [
    {
      title: "Email",
      dataIndex: "email",
      key: "email",
    },
    {
      title: "Họ tên",
      key: "name",
      render: (_, record) => {
        const name = [record.firstName, record.lastName].filter(Boolean).join(" ");
        return name || <span className="text-white/40">—</span>;
      },
    },
    {
      title: "Vai trò hệ thống",
      dataIndex: "systemRole",
      key: "systemRole",
      render: (role: SystemRole) => <Tag color={ROLE_COLOR[role]}>{role}</Tag>,
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      render: (status: UserStatus) => <Tag color={STATUS_COLOR[status]}>{STATUS_LABEL[status]}</Tag>,
    },
    {
      title: "Ngày tạo",
      dataIndex: "createdAt",
      key: "createdAt",
      render: (createdAt: string | null) =>
        // null với tài khoản tạo trước khi thêm cột — dấu gạch, không "Invalid Date"
        // (docs/admin-frontend-plan.md mục 4).
        createdAt ? new Date(createdAt).toLocaleString("vi-VN") : "—",
    },
  ];

  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-center justify-between gap-3">
        <Title level={3} className="!mb-0 !text-white">
          Người dùng
        </Title>
        {isSuperAdmin && (
          <Button type="primary" icon={<PlusOutlined />} onClick={() => setCreateOpen(true)}>
            Tạo tài khoản vận hành
          </Button>
        )}
      </div>

      {createOpen && (
        <CreateAdminAccountModal
          onClose={(created) => {
            setCreateOpen(false);
            if (created) loadUsers();
          }}
          onViewDetail={(userId) => router.push(`/admin/users/${userId}`)}
        />
      )}

      <Card>
        <div className="flex flex-wrap items-center gap-3">
          <Input.Search
            placeholder="Tìm theo email hoặc tên"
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
            className="w-full sm:w-48"
          />
          <Select
            placeholder="Vai trò hệ thống"
            allowClear
            value={systemRole}
            onChange={(value) => {
              setSystemRole(value);
              setPage(0);
            }}
            options={ROLE_OPTIONS}
            className="w-full sm:w-48"
          />
        </div>
      </Card>

      {loadError ? (
        <Alert
          type="error"
          message="Không tải được danh sách người dùng"
          description={loadError}
          showIcon
          action={
            <Button size="small" icon={<ReloadOutlined />} onClick={loadUsers}>
              Thử lại
            </Button>
          }
        />
      ) : (
        <Card>
          <Table<AdminUserResponse>
            rowKey="id"
            loading={loading}
            columns={columns}
            dataSource={data}
            locale={{ emptyText: "Không có người dùng nào khớp bộ lọc" }}
            onRow={(record) => ({
              onClick: () => router.push(`/admin/users/${record.id}`),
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
