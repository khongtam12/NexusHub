"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { Alert, Button, Card, Descriptions, Empty, Skeleton, Table, Tag, Typography } from "antd";
import { ArrowLeftOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminTenantService,
  type AdminTenantDetailResponse,
  type AdminTenantMemberResponse,
  type TenantStatus,
} from "@/services/admin-tenant.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { ReasonConfirmModal } from "@/components/admin/reason-confirm-modal";
import { TenantConnectionHealthCard } from "./tenant-connection-health-card";

const { Title } = Typography;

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

// Khớp LOCK_TOGGLEABLE_STATUSES ở AdminTenantService (backend) — chỉ hai trạng thái này mới
// đổi qua lại được bằng nút khoá/mở khoá. Ẩn hẳn nút ở trạng thái khác thay vì để bấm rồi ăn 409,
// vì đây là quy tắc chắc chắn biết trước từ backend, không phải suy đoán.
const LOCK_TOGGLEABLE_STATUSES: TenantStatus[] = ["ACTIVE", "SUSPENDED"];

type ActiveModal = "status" | "delete" | "restore" | null;

function formatDate(value: string | null): string {
  return value ? new Date(value).toLocaleString("vi-VN") : "—";
}

/**
 * Chi tiết tenant + bốn thao tác: khoá/mở khoá, xoá (mềm), khôi phục (P2 frontend).
 *
 * Cùng cấu trúc với admin-user-detail-page.tsx: phân quyền trên giao diện chỉ là lớp tiện dụng
 * (ẩn/hiện nút theo isSuperAdmin) — backend mới là nơi quyết định thật.
 */
export function AdminTenantDetailPage() {
  const params = useParams<{ tenantId: string }>();
  const router = useRouter();
  const { isSuperAdmin } = useAdminRole();

  const [detail, setDetail] = useState<AdminTenantDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeModal, setActiveModal] = useState<ActiveModal>(null);
  const [submitting, setSubmitting] = useState(false);

  const tenantId = params.tenantId;

  const loadDetail = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const result = await adminTenantService.getById(tenantId);
      setDetail(result);
    } catch (err) {
      console.error("Failed to load admin tenant detail", err);
      setLoadError(err instanceof ApiError ? err.message : "Không tải được thông tin tenant");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    loadDetail();
  }, [loadDetail]);

  const closeModal = () => setActiveModal(null);

  const runAction = async (action: () => Promise<void>, successMessage: string) => {
    try {
      setSubmitting(true);
      await action();
      toast.success(successMessage);
      closeModal();
      await loadDetail();
    } catch (err) {
      console.error("Admin tenant action failed", err);
      toast.error(err instanceof ApiError ? err.message : "Thao tác thất bại, thử lại");
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return <Skeleton active paragraph={{ rows: 6 }} />;
  }

  if (loadError || !detail) {
    return (
      <Alert
        type="error"
        message="Không tải được thông tin tenant"
        description={loadError || undefined}
        showIcon
        action={
          <Button size="small" onClick={loadDetail}>
            Thử lại
          </Button>
        }
      />
    );
  }

  const { tenant, members, owner, membersUnavailable } = detail;
  const canToggleLock = LOCK_TOGGLEABLE_STATUSES.includes(tenant.status);
  const canDelete = LOCK_TOGGLEABLE_STATUSES.includes(tenant.status);
  const canRestore = tenant.status === "DELETING";
  const isSuspended = tenant.status === "SUSPENDED";

  const memberColumns = [
    { title: "User ID", dataIndex: "userId", key: "userId" },
    { title: "Tên", dataIndex: "name", key: "name" },
    { title: "Email", dataIndex: "email", key: "email" },
    {
      title: "Vai trò",
      dataIndex: "role",
      key: "role",
      render: (role: string) => (role === "OWNER" ? <Tag color="gold">OWNER</Tag> : role),
    },
    { title: "Trạng thái", dataIndex: "status", key: "status" },
    {
      title: "Tham gia lúc",
      dataIndex: "joinedAt",
      key: "joinedAt",
      render: (joinedAt: string) => formatDate(joinedAt),
    },
  ];

  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-center gap-3">
        <Button icon={<ArrowLeftOutlined />} onClick={() => router.push("/admin/tenants")}>
          Danh sách
        </Button>
        <Title level={3} className="!mb-0 !text-white">
          {tenant.name}
        </Title>
      </div>

      <Card title="Thông tin tenant">
        <Descriptions column={2} bordered size="small">
          <Descriptions.Item label="Tên">{tenant.name}</Descriptions.Item>
          <Descriptions.Item label="Slug">{tenant.slug}</Descriptions.Item>
          <Descriptions.Item label="App ID">{tenant.appId}</Descriptions.Item>
          <Descriptions.Item label="Trạng thái">
            <Tag color={STATUS_COLOR[tenant.status]}>{STATUS_LABEL[tenant.status]}</Tag>
          </Descriptions.Item>
          <Descriptions.Item label="Chế độ hoạt động">{tenant.activeMode}</Descriptions.Item>
          {tenant.status === "DELETING" && (
            <Descriptions.Item label="Hạn khôi phục">{formatDate(tenant.deletedAt)}</Descriptions.Item>
          )}
          <Descriptions.Item label="Giới hạn agent">{tenant.maxAgents ?? "—"}</Descriptions.Item>
          <Descriptions.Item label="Giới hạn kênh">{tenant.maxChannels ?? "—"}</Descriptions.Item>
          <Descriptions.Item label="Giới hạn dung lượng KB (MB)">
            {tenant.maxKbSizeMb ?? "—"}
          </Descriptions.Item>
          <Descriptions.Item label="Ngày tạo">{formatDate(tenant.createdAt)}</Descriptions.Item>
          <Descriptions.Item label="Cập nhật lần cuối">{formatDate(tenant.updatedAt)}</Descriptions.Item>
        </Descriptions>
        <p className="!mb-0 !mt-3 text-xs text-white/40">
          Ba giới hạn trên chỉ lưu trữ — chưa service nào đọc để chặn khi vượt (P3).
        </p>
      </Card>

      {isSuperAdmin && (
        <Card title="Thao tác">
          <div className="flex flex-wrap gap-2">
            {canToggleLock && (
              <Button danger={!isSuspended} onClick={() => setActiveModal("status")}>
                {isSuspended ? "Mở khoá tenant" : "Khoá tenant"}
              </Button>
            )}
            {canDelete && (
              <Button danger onClick={() => setActiveModal("delete")}>
                Xoá tenant
              </Button>
            )}
            {canRestore && <Button onClick={() => setActiveModal("restore")}>Khôi phục tenant</Button>}
          </div>
        </Card>
      )}

      <TenantConnectionHealthCard tenantId={tenant.id} />

      <Card title="Thành viên">
        {membersUnavailable && (
          <Alert
            type="warning"
            showIcon
            className="!mb-4"
            message="Không lấy được danh sách thành viên"
            description="membership-service không phản hồi. Đây không có nghĩa là tenant không có thành viên nào."
          />
        )}
        {owner && (
          <p className="!mb-4 text-sm text-white/70">
            Chủ sở hữu: <span className="font-medium text-white">{owner.email}</span>
          </p>
        )}
        {members.length === 0 && !membersUnavailable ? (
          <Empty description="Chưa có thành viên nào" />
        ) : (
          <Table<AdminTenantMemberResponse>
            rowKey="id"
            size="small"
            pagination={false}
            columns={memberColumns}
            dataSource={members}
          />
        )}
      </Card>

      <ReasonConfirmModal
        open={activeModal === "status"}
        title={isSuspended ? "Mở khoá tenant" : "Khoá tenant"}
        description={
          isSuspended
            ? "Thành viên sẽ truy cập lại được workspace ngay."
            : "Mọi request tới workspace này (trừ trang xem danh sách workspace) sẽ bị chặn cho tới khi mở khoá."
        }
        confirmText={isSuspended ? "Mở khoá" : "Khoá tenant"}
        danger={!isSuspended}
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () =>
              adminTenantService
                .changeStatus(tenant.id, { status: isSuspended ? "ACTIVE" : "SUSPENDED", reason })
                .then(() => undefined),
            isSuspended ? "Đã mở khoá tenant" : "Đã khoá tenant"
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "delete"}
        title="Xoá tenant"
        description="Workspace sẽ chuyển sang trạng thái chờ xoá, thành viên bị chặn truy cập ngay. Có thể khôi phục trong thời hạn cho phép."
        confirmText="Xoá tenant"
        danger
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () => adminTenantService.delete(tenant.id, reason).then(() => undefined),
            "Đã lên lịch xoá tenant"
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "restore"}
        title="Khôi phục tenant"
        description="Workspace trở lại trạng thái hoạt động, thành viên truy cập lại được ngay."
        confirmText="Khôi phục"
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () => adminTenantService.restore(tenant.id, reason).then(() => undefined),
            "Đã khôi phục tenant"
          )
        }
      />
    </div>
  );
}
