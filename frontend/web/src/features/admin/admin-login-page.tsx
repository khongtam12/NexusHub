"use client";

import { Suspense, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Alert, Button, Card, Form, Input, Spin, Typography } from "antd";
import { LockOutlined, MailOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { authService } from "@/services/auth.service";
import { ApiError } from "@/services/api";
import { getSessionNotice } from "@/lib/session-notice";

const { Title, Text } = Typography;

interface LoginFormValues {
  email: string;
  password: string;
}

function AdminLoginForm() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const redirectUrl = searchParams.get("redirect") || "/admin";

  const [form] = Form.useForm<LoginFormValues>();
  const [loading, setLoading] = useState(false);
  const sessionNotice = getSessionNotice(searchParams.get("reason"));
  const [error, setError] = useState(sessionNotice?.tone === "error" ? sessionNotice.message : "");
  const successNotice = sessionNotice?.tone === "success" ? sessionNotice.message : "";

  const handleFinish = async (values: LoginFormValues) => {
    setLoading(true);
    setError("");

    try {
      const user = await authService.login({
        email: values.email.trim(),
        password: values.password,
      });

      const role = user.systemRole;
      if (role !== "SUPER_ADMIN" && role !== "SUPPORT_ADMIN") {
        await authService.logout();
        setError(
          "Tài khoản này không phải tài khoản vận hành hệ thống. Khu vực quản trị chỉ dành cho SUPPORT_ADMIN và SUPER_ADMIN."
        );
        return;
      }

      router.push(redirectUrl);
    } catch (err: unknown) {
      const message =
        err instanceof ApiError
          ? err.message
          : "Email hoặc mật khẩu không đúng. Vui lòng thử lại.";
      setError(message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-[#090a0d] px-4">
      <Card className="w-full max-w-sm" variant="outlined">
        <Title level={3} className="!mb-1 !text-center">
          Đăng nhập quản trị
        </Title>
        <Text type="secondary" className="!mb-6 block text-center">
          Dành cho tài khoản vận hành nền tảng
        </Text>

        {successNotice && !error && <Alert type="success" message={successNotice} showIcon className="!mb-4" />}

        {error && (
          <Alert
            type="error"
            message={error}
            showIcon
            closable
            onClose={() => setError("")}
            className="!mb-4"
          />
        )}

        <Form form={form} layout="vertical" onFinish={handleFinish} disabled={loading}>
          <Form.Item
            name="email"
            label="Email"
            rules={[
              { required: true, message: "Nhập email" },
              { type: "email", message: "Email không đúng định dạng" },
            ]}
          >
            <Input prefix={<MailOutlined />} placeholder="admin@nexushub.com" autoFocus />
          </Form.Item>
          <Form.Item
            name="password"
            label="Mật khẩu"
            rules={[{ required: true, message: "Nhập mật khẩu" }]}
          >
            <Input.Password prefix={<LockOutlined />} placeholder="••••••••" />
          </Form.Item>
          <Form.Item className="!mb-0">
            <Button type="primary" htmlType="submit" loading={loading} block>
              Đăng nhập
            </Button>
          </Form.Item>
        </Form>
      </Card>
    </div>
  );
}

export function AdminLoginPage() {
  return (
    <CrmAntdProvider>
      <Suspense
        fallback={
          <div className="flex min-h-screen items-center justify-center bg-[#090a0d]">
            <Spin size="large" />
          </div>
        }
      >
        <AdminLoginForm />
      </Suspense>
    </CrmAntdProvider>
  );
}
