"use client";

import React, { useEffect, useState } from "react";
import { X, Inbox, KeyRound, Loader2, Bot } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { useAuthStore } from "@/stores/auth-store";
import { conversationService, TeamInboxItem } from "@/services/conversation.service";

interface ZaloBotModalFormProps {
  isOpen: boolean;
  editingChannelId: string | null;
  initialDisplayName: string;
  initialTargetInboxId?: string;
  maskedBotToken?: string;
  botName?: string;
  onClose: () => void;
  onSaveSuccess: (data: { displayName: string; botToken: string; targetInboxId: string }) => Promise<void>;
}

function describeError(err: unknown, fallback: string): string {
  const body = (err as { response?: { data?: unknown } })?.response?.data;
  const reason = typeof body === "string" ? body : (err as { message?: string })?.message;
  return typeof reason === "string" && reason.trim() ? reason : fallback;
}

export function ZaloBotModalForm({
  isOpen,
  editingChannelId,
  initialDisplayName,
  initialTargetInboxId = "",
  maskedBotToken,
  botName,
  onClose,
  onSaveSuccess,
}: ZaloBotModalFormProps) {
  const user = useAuthStore((state) => state.user);
  const tenantId = user?.lastActiveTenantId;

  const [displayName, setDisplayName] = useState(initialDisplayName);
  const [botToken, setBotToken] = useState("");
  const [targetInboxId, setTargetInboxId] = useState(initialTargetInboxId);
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxItem[]>([]);
  const [isSaving, setIsSaving] = useState(false);
  const [errors, setErrors] = useState<{ displayName?: string; botToken?: string }>({});

  useEffect(() => {
    if (tenantId && isOpen) {
      conversationService
        .getInboxesByTenant(tenantId)
        .then((data) => setTeamInboxes(data))
        .catch((err) => console.error("Lỗi lấy danh sách Team Inboxes:", err));
    }
  }, [tenantId, isOpen]);

  if (!isOpen) return null;

  const handleSubmit = async () => {
    const newErrors: { displayName?: string; botToken?: string } = {};
    if (!displayName.trim()) {
      newErrors.displayName = "Vui lòng nhập tên kênh nội bộ!";
    }
    if (!editingChannelId && !botToken.trim()) {
      newErrors.botToken = "Vui lòng dán token của bot Zalo!";
    }
    if (Object.keys(newErrors).length > 0) {
      setErrors(newErrors);
      toast.warning("Vui lòng bổ sung đầy đủ các thông tin bắt buộc!");
      return;
    }

    setErrors({});
    setIsSaving(true);
    try {
      await onSaveSuccess({ displayName: displayName.trim(), botToken: botToken.trim(), targetInboxId });
      onClose();
    } catch (err: unknown) {
      console.error("Lỗi khi lưu kênh Zalo Bot:", err);
      toast.error(describeError(err, "Lưu kênh thất bại, vui lòng thử lại!"));
    } finally {
      setIsSaving(false);
    }
  };

  const inputClass = (hasError?: string) =>
    `w-full bg-[#090a0d] border rounded-xl p-2.5 text-xs text-white outline-none transition ${
      hasError
        ? "border-rose-500 focus:border-rose-500 ring-1 ring-rose-500/30 bg-rose-500/5"
        : "border-slate-800 focus:border-blue-500"
    }`;

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 z-50 overflow-y-auto animate-in fade-in duration-200">
      <div className="bg-[#14151b] border border-slate-800 rounded-2xl max-w-lg w-full overflow-hidden shadow-2xl">
        <div className="p-6 space-y-4">
          <div className="flex items-center justify-between border-b border-slate-800 pb-3">
            <h3 className="font-bold text-sm text-white flex items-center gap-2">
              <Bot className="w-4 h-4 text-blue-400" />
              <span>{editingChannelId ? "Chỉnh Sửa Kênh Zalo Bot" : "Kết Nối Zalo Bot"}</span>
            </h3>
            <button type="button" onClick={onClose} className="text-slate-500 hover:text-slate-300 p-1 cursor-pointer">
              <X className="w-4 h-4" />
            </button>
          </div>

          <div>
            <label className="text-xs text-slate-400 block mb-1 font-medium">
              Tên Kênh Nội Bộ <span className="text-rose-500">*</span>
            </label>
            <input
              type="text"
              placeholder="VD: Bot Zalo Hỗ Trợ Khách Hàng"
              value={displayName}
              onChange={(e) => {
                setDisplayName(e.target.value);
                if (errors.displayName) setErrors((prev) => ({ ...prev, displayName: undefined }));
              }}
              className={inputClass(errors.displayName)}
            />
            {errors.displayName && <p className="text-rose-400 text-[11px] mt-1.5 font-medium">{errors.displayName}</p>}
          </div>

          <div>
            <label className="text-xs text-slate-400 mb-1 flex items-center gap-1 font-medium">
              <KeyRound className="w-3.5 h-3.5 text-blue-400" />
              <span>Bot Token {!editingChannelId && <span className="text-rose-500">*</span>}</span>
            </label>
            <input
              type="password"
              autoComplete="off"
              placeholder={editingChannelId ? "Để trống nếu giữ nguyên token hiện tại" : "1234567890:abc..."}
              value={botToken}
              onChange={(e) => {
                setBotToken(e.target.value);
                if (errors.botToken) setErrors((prev) => ({ ...prev, botToken: undefined }));
              }}
              className={`${inputClass(errors.botToken)} font-mono`}
            />
            {errors.botToken && <p className="text-rose-400 text-[11px] mt-1.5 font-medium">{errors.botToken}</p>}
            {editingChannelId && maskedBotToken && (
              <p className="text-[11px] text-slate-500 mt-1.5 font-mono">
                Token hiện tại: {maskedBotToken}
                {botName ? ` — ${botName}` : ""}
              </p>
            )}
            <p className="text-[11px] text-slate-500 mt-1.5 leading-relaxed">
              Trên app Zalo, tìm Official Account <span className="text-slate-400">Zalo Bot Manager</span>, chọn{" "}
              <span className="text-slate-400">Tạo bot</span>. Token được gửi về tin nhắn Zalo của bạn. Đây là Zalo
              Bot, không phải Zalo OA.
            </p>
          </div>

          <div>
            <label className="text-xs text-slate-400 mb-1 flex items-center gap-1">
              <Inbox className="w-3.5 h-3.5 text-blue-400" />
              <span>Hòm Thư Phòng Ban Tiếp Nhận</span>
            </label>
            <select
              value={targetInboxId}
              onChange={(e) => setTargetInboxId(e.target.value)}
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-blue-500"
            >
              <option value="">-- Mặc định (General / Unassigned Inbox) --</option>
              {(Array.isArray(teamInboxes) ? teamInboxes : []).map((inbox) => (
                <option key={inbox.id} value={inbox.id}>
                  {inbox.name}
                </option>
              ))}
            </select>
          </div>

          <div className="flex items-center gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              disabled={isSaving}
              className="flex-1 py-2.5 bg-slate-800/80 hover:bg-slate-700 text-xs font-medium rounded-xl transition text-slate-200 cursor-pointer disabled:opacity-50"
            >
              Hủy Bỏ
            </button>
            <button
              type="button"
              onClick={handleSubmit}
              disabled={isSaving}
              className="flex-1 py-2.5 bg-blue-600 hover:bg-blue-700 text-white text-xs font-semibold rounded-xl transition flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60"
            >
              {isSaving && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
              <span>{editingChannelId ? "Lưu Thay Đổi" : "Kết Nối Bot"}</span>
            </button>
          </div>

          <p className="text-[11px] text-slate-500 leading-relaxed border-t border-slate-800 pt-3">
            Khi lưu, hệ thống kiểm tra token với Zalo rồi đăng ký webhook. Token sai thì kênh không được tạo và bạn sẽ
            thấy lý do cụ thể.
          </p>
        </div>
      </div>
    </div>
  );
}
