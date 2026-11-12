"use client";

import { Modal } from "antd";
import { ChangePasswordForm } from "@/components/account/change-password-form";

interface ChangePasswordModalProps {
  onClose: () => void;
}

export function ChangePasswordModal({ onClose }: ChangePasswordModalProps) {
  return (
    <Modal open title="Change password" onCancel={onClose} footer={null} mask={{ closable: false }}>
      <ChangePasswordForm
        onCancel={onClose}
        onChanged={() => {
          window.location.href = "/admin/login?reason=password-changed";
        }}
      />
    </Modal>
  );
}
