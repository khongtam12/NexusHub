"use client";

import React from "react";
import { Modal, Button } from "antd";
import {
  ExclamationCircleOutlined,
  WarningOutlined,
  InfoCircleOutlined,
  CheckCircleOutlined,
} from "@ant-design/icons";

export type ModalVariant = "danger" | "warning" | "info" | "success";

export interface ConfirmationModalProps {
  open: boolean;
  onCancel: () => void;
  onConfirm: () => void;
  title: string;
  description: React.ReactNode;
  type?: ModalVariant;
  confirmText?: string;
  cancelText?: string;
  loading?: boolean;
  disabled?: boolean;
  extraContent?: React.ReactNode;
  icon?: React.ReactNode;
  extraFooterActions?: React.ReactNode;
}

export function ConfirmationModal({
  open,
  onCancel,
  onConfirm,
  title,
  description,
  type = "info",
  confirmText = "Confirm",
  cancelText = "Cancel",
  loading = false,
  disabled = false,
  extraContent,
  icon,
  extraFooterActions,
}: ConfirmationModalProps) {
  // Determine icon based on modal variant
  const renderIcon = () => {
    if (icon) return icon;
    switch (type) {
      case "danger":
        return (
          <ExclamationCircleOutlined className="text-red-500 text-base shrink-0" />
        );
      case "warning":
        return (
          <WarningOutlined className="text-amber-500 text-base shrink-0" />
        );
      case "success":
        return (
          <CheckCircleOutlined className="text-[#2CC9A1] text-base shrink-0" />
        );
      case "info":
      default:
        return (
          <InfoCircleOutlined className="text-[#DCE6F2] text-base shrink-0" />
        );
    }
  };

  // Determine confirm button props and classes
  const getConfirmButtonClasses = () => {
    switch (type) {
      case "danger":
        return "";
      case "warning":
        return "!bg-amber-600 hover:!bg-amber-500 !text-white font-semibold";
      case "success":
        return "!bg-[#2CC9A1] hover:!bg-[#26b18e] !text-[#090a0d] font-semibold";
      case "info":
      default:
        return "!bg-[#DCE6F2] hover:!bg-[#EBF1F7] !text-[#090a0d] font-semibold";
    }
  };

  return (
    <Modal
      title={
        <div className="flex items-center gap-2.5 text-base font-semibold text-[#F5F6F8]">
          {renderIcon()}
          <span>{title}</span>
        </div>
      }
      open={open}
      onCancel={onCancel}
      footer={
        <div className="flex items-center justify-end gap-2.5 pt-2">
          {extraFooterActions}
          <Button
            key="cancel"
            onClick={onCancel}
            disabled={loading}
            className="h-9! px-3.5! rounded-lg! text-xs bg-transparent! border-[#242A35]! hover:border-[#343D4C]! text-[#B5BBC5]! hover:text-[#F5F6F8]! transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
          >
            {cancelText}
          </Button>
          <Button
            key="confirm"
            type="primary"
            danger={type === "danger"}
            loading={loading}
            disabled={disabled}
            onClick={onConfirm}
            className={`h-9! px-4! rounded-lg! text-xs transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#191E28] ${getConfirmButtonClasses()}`}
          >
            {confirmText}
          </Button>
        </div>
      }
    >
      <div className="space-y-3.5 pt-2 text-xs sm:text-sm leading-relaxed text-[#B5BBC5]">
        {typeof description === "string" ? <p>{description}</p> : description}
        {extraContent}
      </div>
    </Modal>
  );
}
