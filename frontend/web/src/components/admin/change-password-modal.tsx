"use client";

import { Modal } from "antd";
import { ChangePasswordForm } from "@/components/account/change-password-form";

interface ChangePasswordModalProps {
  onClose: () => void;
}

/**
 * Mounted only while open (the caller unmounts it on close), so every opening starts with an empty
 * form. After a successful change the server has revoked every session and cleared the cookies;
 * a hard navigation avoids racing AdminGuard, which would otherwise redirect and drop the notice.
 */
export function ChangePasswordModal({ onClose }: ChangePasswordModalProps) {
  return (
    <Modal open title="Change password" onCancel={onClose} footer={null} maskClosable={false}>
      <ChangePasswordForm
        onCancel={onClose}
        onChanged={() => {
          window.location.href = "/admin/login?reason=password-changed";
        }}
      />
    </Modal>
  );
}
