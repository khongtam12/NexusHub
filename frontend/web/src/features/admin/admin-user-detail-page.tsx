"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { Alert, Button, Card, Descriptions, Empty, Skeleton, Table, Tag, Typography } from "antd";
import { ArrowLeftOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminUserDetailResponse,
  type SystemRole,
  type TenantMembershipResponse,
  type UserStatus,
} from "@/services/admin.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { useAuthStore } from "@/stores/auth-store";
import { ReasonConfirmModal } from "@/components/admin/reason-confirm-modal";
import { ChangeSystemRoleModal } from "@/components/admin/change-system-role-modal";

const { Title } = Typography;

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

const ROLE_COLOR: Record<SystemRole, string> = {
  SUPER_ADMIN: "gold",
  SUPPORT_ADMIN: "blue",
  USER: "default",
};

type ActiveModal = "role" | "status" | "logout" | "passwordReset" | null;

function formatDate(value: string | null): string {
  // null với tài khoản tạo trước khi thêm cột — dấu gạch, không "Invalid Date"
  // (docs/admin-frontend-plan.md mục 4).
  return value ? new Date(value).toLocaleString("vi-VN") : "—";
}

/**
 * Chi tiết người dùng + bốn thao tác (F3, docs/admin-frontend-plan.md).
 *
 * Phân quyền trên giao diện chỉ là lớp tiện dụng (ẩn/hiện nút) — backend mới là nơi quyết
 * định, nên KHÔNG tự đoán trước mọi quy tắc nghiệp vụ. Hai ngoại lệ biết chắc chắn từ dữ liệu
 * đã tải, không phải suy đoán trạng thái động: chặn thao tác lên chính mình (targetId ===
 * actorId), và chặn đổi vai trò hệ thống khi target đang là USER — mô hình tài khoản admin
 * tách biệt vĩnh viễn khỏi khách hàng (docs/admin-account-model-fix-plan.md mục 2), backend
 * luôn trả ADMIN_TARGET_NOT_ADMIN cho trường hợp này nên bấm được cũng chỉ để nhận lỗi. Các
 * quy tắc còn lại (không hạ cấp SUPER_ADMIN cuối cùng...) để backend tự trả lỗi, hiển thị
 * nguyên văn message (mục 5.1 của plan).
 */
export function AdminUserDetailPage() {
  const params = useParams<{ userId: string }>();
  const router = useRouter();
  const { isSuperAdmin } = useAdminRole();
  const currentUserId = useAuthStore((state) => state.user?.id);

  const [detail, setDetail] = useState<AdminUserDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeModal, setActiveModal] = useState<ActiveModal>(null);
  const [submitting, setSubmitting] = useState(false);

  const userId = params.userId;

  const loadDetail = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const result = await adminService.getUserById(userId);
      setDetail(result);
    } catch (err) {
      console.error("Failed to load admin user detail", err);
      setLoadError(err instanceof ApiError ? err.message : "Không tải được thông tin người dùng");
    } finally {
      setLoading(false);
    }
  }, [userId]);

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
      console.error("Admin action failed", err);
      // Lỗi nghiệp vụ (không tự đổi vai trò mình, không hạ SUPER_ADMIN cuối...) đều trả 400,
      // không phân biệt loại (docs/admin-frontend-plan.md mục 5.1) — hiển thị thẳng message.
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
        message="Không tải được thông tin người dùng"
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

  const { user, memberships, membershipsUnavailable } = detail;
  const isSelf = currentUserId === user.id;
  const isCustomerAccount = user.systemRole === "USER";
  const isSuspended = user.status === "SUSPENDED";

  const membershipColumns = [
    { title: "Tenant ID", dataIndex: "tenantId", key: "tenantId" },
    { title: "Vai trò", dataIndex: "role", key: "role" },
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
        <Button icon={<ArrowLeftOutlined />} onClick={() => router.push("/admin/users")}>
          Danh sách
        </Button>
        <Title level={3} className="!mb-0 !text-white">
          {user.email}
        </Title>
      </div>

      <Card title="Thông tin tài khoản">
        <Descriptions column={2} bordered size="small">
          <Descriptions.Item label="Email">{user.email}</Descriptions.Item>
          <Descriptions.Item label="Họ tên">
            {[user.firstName, user.lastName].filter(Boolean).join(" ") || "—"}
          </Descriptions.Item>
          <Descriptions.Item label="Vai trò hệ thống">
            <Tag color={ROLE_COLOR[user.systemRole]}>{user.systemRole}</Tag>
          </Descriptions.Item>
          <Descriptions.Item label="Trạng thái">
            <Tag color={STATUS_COLOR[user.status]}>{STATUS_LABEL[user.status]}</Tag>
          </Descriptions.Item>
          <Descriptions.Item label="Tenant hoạt động gần nhất">
            {user.lastActiveTenantId || "—"}
          </Descriptions.Item>
          <Descriptions.Item label="Ngày tạo">{formatDate(user.createdAt)}</Descriptions.Item>
          <Descriptions.Item label="Cập nhật lần cuối">{formatDate(user.updatedAt)}</Descriptions.Item>
        </Descriptions>
      </Card>

      <Card title="Thao tác">
        <div className="flex flex-wrap gap-2">
          {isSuperAdmin && (
            <Button
              disabled={isSelf || isCustomerAccount}
              title={
                isSelf
                  ? "Không thể tự đổi vai trò của chính mình"
                  : isCustomerAccount
                    ? "Tài khoản khách hàng không có đường lên admin — dùng \"Tạo tài khoản vận hành\" nếu cần thêm admin"
                    : undefined
              }
              onClick={() => setActiveModal("role")}
            >
              Đổi vai trò hệ thống
            </Button>
          )}
          {isSuperAdmin && (
            <Button
              danger={!isSuspended}
              disabled={isSelf}
              title={isSelf ? "Không thể tự khoá/mở khoá chính mình" : undefined}
              onClick={() => setActiveModal("status")}
            >
              {isSuspended ? "Mở khoá tài khoản" : "Khoá tài khoản"}
            </Button>
          )}
          <Button onClick={() => setActiveModal("logout")}>Buộc đăng xuất</Button>
          {/* Cả hai vai trò admin đều được gửi, như buộc đăng xuất. Hai điều kiện chặn là quy tắc cố
              định của backend, biết chắc từ dữ liệu đã tải: không gửi cho tài khoản admin, và không
              gửi cho tài khoản đang bị khoá. */}
          <Button
            disabled={!isCustomerAccount || isSuspended}
            title={
              !isCustomerAccount
                ? "Không gửi mã đặt lại mật khẩu cho tài khoản quản trị"
                : isSuspended
                  ? "Tài khoản đang bị khoá — mở khoá trước khi gửi mã đặt lại mật khẩu"
                  : undefined
            }
            onClick={() => setActiveModal("passwordReset")}
          >
            Gửi mã đặt lại mật khẩu
          </Button>
        </div>
      </Card>

      <Card title="Workspace">
        {membershipsUnavailable && (
          <Alert
            type="warning"
            showIcon
            className="!mb-4"
            message="Không lấy được danh sách workspace"
            description="membership-service không phản hồi. Đây không có nghĩa là người dùng không có workspace nào."
          />
        )}
        {memberships.length === 0 && !membershipsUnavailable ? (
          <Empty description="Chưa tham gia workspace nào" />
        ) : (
          <Table<TenantMembershipResponse>
            rowKey="id"
            size="small"
            pagination={false}
            columns={membershipColumns}
            dataSource={memberships}
          />
        )}
      </Card>

      <ChangeSystemRoleModal
        open={activeModal === "role"}
        currentRole={user.systemRole}
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(values) =>
          runAction(
            () => adminService.changeSystemRole(user.id, values).then(() => undefined),
            "Đã đổi vai trò hệ thống"
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "status"}
        title={isSuspended ? "Mở khoá tài khoản" : "Khoá tài khoản"}
        description={
          isSuspended
            ? "Tài khoản sẽ đăng nhập lại được ngay."
            : "Tài khoản bị đăng xuất khỏi mọi thiết bị ngay lập tức và không đăng nhập lại được cho tới khi mở khoá. Người dùng sẽ thấy thông báo tài khoản đã bị tạm khoá."
        }
        confirmText={isSuspended ? "Mở khoá" : "Khoá tài khoản"}
        danger={!isSuspended}
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () =>
              adminService
                .changeStatus(user.id, { status: isSuspended ? "ACTIVE" : "SUSPENDED", reason })
                .then(() => undefined),
            isSuspended ? "Đã mở khoá tài khoản" : "Đã khoá tài khoản"
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "logout"}
        title="Buộc đăng xuất"
        description="Đăng xuất tài khoản này khỏi mọi thiết bị ngay lập tức. Người dùng vẫn đăng nhập lại được bình thường."
        confirmText="Buộc đăng xuất"
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(() => adminService.forceLogout(user.id, { reason }), "Đã buộc đăng xuất")
        }
      />

      <ReasonConfirmModal
        open={activeModal === "passwordReset"}
        title="Gửi mã đặt lại mật khẩu"
        description={`Gửi mã 6 số tới ${user.email}, hiệu lực 10 phút. Người dùng tự đặt mật khẩu mới ở trang "Quên mật khẩu" — bạn không thấy mã hay mật khẩu. Mã cũ chưa dùng (nếu có) mất hiệu lực.`}
        confirmText="Gửi mã"
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () => adminService.sendPasswordReset(user.id, { reason }),
            "Đã gửi mã đặt lại mật khẩu"
          )
        }
      />
    </div>
  );
}
