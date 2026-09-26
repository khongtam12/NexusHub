"use client";

import { useState } from "react";
import { Alert, Button, Form, Input, Modal, Select, Typography } from "antd";
import { toast } from "@/components/ui/toast";
import { generatePassword } from "@/lib/password";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminUserResponse,
  type CreateAdminAccountRequest,
} from "@/services/admin.service";

const { Text } = Typography;

interface FormValues {
  email: string;
  firstName?: string;
  lastName?: string;
  systemRole: CreateAdminAccountRequest["systemRole"];
  password: string;
  confirmPassword: string;
  reason: string;
}

interface CreateAdminAccountModalProps {
  onClose: (created: AdminUserResponse | null) => void;
  onViewDetail: (userId: string) => void;
}

const ROLE_OPTIONS: { label: string; value: FormValues["systemRole"] }[] = [
  { label: "SUPPORT_ADMIN — xem dữ liệu và buộc đăng xuất", value: "SUPPORT_ADMIN" },
  { label: "SUPER_ADMIN — toàn quyền vận hành", value: "SUPER_ADMIN" },
];

/**
 * Tạo tài khoản vận hành (chỉ SUPER_ADMIN, backend POST /api/v1/admin/accounts).
 *
 * Cẩn trọng có chủ đích vì đây là tài khoản quyền cao:
 * - Mặc định SUPPORT_ADMIN (quyền tối thiểu); chọn SUPER_ADMIN thì cảnh báo và nút xác nhận đỏ.
 * - Hệ thống chưa có đặt lại mật khẩu (quên mật khẩu) và không buộc đổi ở lần đăng nhập đầu, nên mật
 *   khẩu được cấp có thể được dùng lâu dài: có nút tạo ngẫu nhiên, ô xác nhận để tránh gõ sai, và
 *   mật khẩu chỉ nằm trong bộ nhớ của modal — hiển thị đúng một lần sau khi tạo rồi xoá khi đóng,
 *   không ghi log, không lưu ở đâu khác. Người nhận tự đổi ở mục "Change password" của menu tài khoản.
 * - Email không phân biệt hoa/thường; backend lưu dạng chữ thường, nên màn thành công hiển thị đúng
 *   email đã lưu thay vì chuỗi vừa gõ.
 */
export function CreateAdminAccountModal({ onClose, onViewDetail }: CreateAdminAccountModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [submitting, setSubmitting] = useState(false);
  const [created, setCreated] = useState<AdminUserResponse | null>(null);
  const [issuedPassword, setIssuedPassword] = useState("");
  const [error, setError] = useState("");
  const selectedRole = Form.useWatch("systemRole", form);

  // Nơi gọi gỡ (unmount) component khi đóng, nên form, mật khẩu đã cấp và thông báo lỗi đều bị
  // huỷ cùng lúc — mỗi lần mở là một phiên hoàn toàn mới, không mang dữ liệu cũ sang.
  const close = () => onClose(created);

  const fillGeneratedPassword = () => {
    const generated = generatePassword();
    form.setFieldsValue({ password: generated, confirmPassword: generated });
  };

  const copyPassword = async () => {
    try {
      await navigator.clipboard.writeText(issuedPassword);
      toast.success("Đã sao chép mật khẩu");
    } catch {
      toast.error("Không sao chép được, hãy chọn và sao chép thủ công");
    }
  };

  const handleSubmit = async () => {
    let values: FormValues;
    try {
      values = await form.validateFields();
    } catch {
      return;
    }

    setSubmitting(true);
    setError("");
    try {
      const account = await adminService.createAdminAccount({
        email: values.email.trim(),
        password: values.password,
        firstName: values.firstName?.trim() || undefined,
        lastName: values.lastName?.trim() || undefined,
        systemRole: values.systemRole,
        reason: values.reason.trim(),
      });
      setIssuedPassword(values.password);
      form.resetFields(["password", "confirmPassword"]);
      setCreated(account);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Không tạo được tài khoản, thử lại");
    } finally {
      setSubmitting(false);
    }
  };

  if (created) {
    return (
      <Modal
        open
        title="Đã tạo tài khoản vận hành"
        onCancel={close}
        maskClosable={false}
        footer={[
          <Button key="detail" onClick={() => { const id = created.id; close(); onViewDetail(id); }}>
            Xem chi tiết
          </Button>,
          <Button key="close" type="primary" onClick={close}>
            Đóng
          </Button>,
        ]}
      >
        <div className="flex flex-col gap-3">
          <Text>
            Tài khoản <strong>{created.email}</strong> đã được tạo với vai trò{" "}
            <strong>{created.systemRole}</strong>. Đăng nhập tại trang đăng nhập quản trị bằng
            email này.
          </Text>
          <Alert
            type="warning"
            showIcon
            message="Mật khẩu chỉ hiển thị một lần"
            description="Hệ thống không lưu và không hiển thị lại mật khẩu. Hãy gửi cho người nhận qua kênh an toàn ngay bây giờ."
          />
          <Input.Password value={issuedPassword} readOnly autoComplete="off" />
          <Button onClick={copyPassword}>Sao chép mật khẩu</Button>
        </div>
      </Modal>
    );
  }

  return (
    <Modal
      open
      title="Tạo tài khoản vận hành"
      onCancel={close}
      onOk={handleSubmit}
      confirmLoading={submitting}
      okText="Tạo tài khoản"
      okButtonProps={{ danger: selectedRole === "SUPER_ADMIN" }}
      cancelText="Huỷ"
      maskClosable={false}
      destroyOnHidden
    >
      <Form<FormValues>
        form={form}
        layout="vertical"
        initialValues={{ systemRole: "SUPPORT_ADMIN" }}
        autoComplete="off"
      >
        {error && <Alert type="error" showIcon message={error} className="!mb-4" />}

        <Form.Item
          name="email"
          label="Email"
          rules={[
            { required: true, whitespace: true, message: "Nhập email" },
            { type: "email", message: "Email không đúng định dạng" },
          ]}
        >
          <Input placeholder="ten@congty.com" autoComplete="off" />
        </Form.Item>

        <div className="grid grid-cols-2 gap-3">
          <Form.Item name="firstName" label="Tên">
            <Input autoComplete="off" />
          </Form.Item>
          <Form.Item name="lastName" label="Họ">
            <Input autoComplete="off" />
          </Form.Item>
        </div>

        <Form.Item name="systemRole" label="Vai trò" rules={[{ required: true, message: "Chọn vai trò" }]}>
          <Select options={ROLE_OPTIONS} />
        </Form.Item>
        {selectedRole === "SUPER_ADMIN" && (
          <Alert
            type="warning"
            showIcon
            className="!mb-4"
            message="SUPER_ADMIN có toàn quyền"
            description="Có thể khoá tài khoản, đổi vai trò và tạo thêm tài khoản vận hành. Chỉ cấp khi thật sự cần."
          />
        )}

        <Form.Item
          name="password"
          label="Mật khẩu"
          extra="Tối thiểu 8 ký tự. Nên dùng mật khẩu ngẫu nhiên; người nhận nên đổi mật khẩu ngay sau lần đăng nhập đầu."
          rules={[
            { required: true, message: "Nhập mật khẩu" },
            { min: 8, message: "Mật khẩu phải có ít nhất 8 ký tự" },
          ]}
        >
          <Input.Password autoComplete="new-password" />
        </Form.Item>
        <Form.Item
          name="confirmPassword"
          label="Nhập lại mật khẩu"
          dependencies={["password"]}
          rules={[
            { required: true, message: "Nhập lại mật khẩu" },
            ({ getFieldValue }) => ({
              validator(_, value) {
                return !value || getFieldValue("password") === value
                  ? Promise.resolve()
                  : Promise.reject(new Error("Hai mật khẩu không khớp"));
              },
            }),
          ]}
        >
          <Input.Password autoComplete="new-password" />
        </Form.Item>
        <Button onClick={fillGeneratedPassword} className="!mb-4">
          Tạo mật khẩu ngẫu nhiên
        </Button>

        <Form.Item
          name="reason"
          label="Lý do"
          rules={[{ required: true, whitespace: true, message: "Nhập lý do tạo tài khoản" }]}
        >
          <Input.TextArea rows={2} placeholder="Ghi lại lý do — sẽ được lưu vào nhật ký quản trị" />
        </Form.Item>
      </Form>
    </Modal>
  );
}
