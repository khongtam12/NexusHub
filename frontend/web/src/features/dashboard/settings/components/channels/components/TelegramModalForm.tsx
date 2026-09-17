"use client";

import React, { useEffect, useState } from "react";
import { X, Inbox, KeyRound, Loader2, Send } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { useAuthStore } from "@/stores/auth-store";
import { conversationService, TeamInboxItem } from "@/services/conversation.service";

interface TelegramModalFormProps {
  isOpen: boolean;
  editingChannelId: string | null;
  initialDisplayName: string;
  initialTargetInboxId?: string;
  /** Token đã che của kênh đang sửa, chỉ để hiển thị. */
  maskedBotToken?: string;
  botUsername?: string;
  onClose: () => void;
  onSaveSuccess: (data: {
    displayName: string;
    botToken: string;
    targetInboxId: string;
  }) => Promise<void>;
}

export function TelegramModalForm({
  isOpen,
  editingChannelId,
  initialDisplayName,
  initialTargetInboxId = "",
  maskedBotToken,
  botUsername,
  onClose,
  onSaveSuccess,
}: TelegramModalFormProps) {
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
      conversationService.getInboxesByTenant(tenantId)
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
    // Khi sửa, để trống nghĩa là giữ nguyên token cũ.
    if (!editingChannelId && !botToken.trim()) {
      newErrors.botToken = "Vui lòng dán Bot Token lấy từ BotFather!";
    }

    if (Object.keys(newErrors).length > 0) {
      setErrors(newErrors);
      toast.warning("Vui lòng bổ sung đầy đủ các thông tin bắt buộc!");
      return;
    }

    setErrors({});
    setIsSaving(true);

    try {
      await onSaveSuccess({
        displayName: displayName.trim(),
        botToken: botToken.trim(),
        targetInboxId,
      });
      onClose();
    } catch (err: unknown) {
      console.error("Lỗi khi lưu kênh Telegram:", err);
      // Backend trả nguyên văn lý do Telegram từ chối (token sai, chưa cấu hình
      // URL công khai...) - hiển thị thẳng thì người dùng biết đường sửa.
      const body = (err as { response?: { data?: unknown } })?.response?.data;
      const reason = typeof body === "string" ? body : (err as { message?: string })?.message;
      toast.error(typeof reason === "string" && reason ? reason : "Lưu kênh thất bại, vui lòng thử lại!");
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 z-50 overflow-y-auto animate-in fade-in duration-200">
      <div className="bg-[#14151b] border border-slate-800 rounded-2xl max-w-lg w-full overflow-hidden shadow-2xl">
        <div className="p-6 space-y-4">
          <div className="flex items-center justify-between border-b border-slate-800 pb-3">
            <h3 className="font-bold text-sm text-white flex items-center gap-2">
              <Send className="w-4 h-4 text-sky-400" />
              <span>{editingChannelId ? "Chỉnh Sửa Kênh Telegram" : "Kết Nối Bot Telegram"}</span>
            </h3>
            <button
              type="button"
              onClick={onClose}
              className="text-slate-500 hover:text-slate-300 p-1 text-xs cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          <div>
            <label className="text-xs text-slate-400 block mb-1 font-medium">
              Tên Kênh Nội Bộ <span className="text-rose-500">*</span>
            </label>
            <input
              type="text"
              placeholder="VD: Bot Hỗ Trợ Khách Hàng"
              value={displayName}
              onChange={(e) => {
                setDisplayName(e.target.value);
                if (errors.displayName) setErrors((prev) => ({ ...prev, displayName: undefined }));
              }}
              className={`w-full bg-[#090a0d] border rounded-xl p-2.5 text-xs text-white outline-none transition ${errors.displayName
                ? "border-rose-500 focus:border-rose-500 ring-1 ring-rose-500/30 bg-rose-500/5"
                : "border-slate-800 focus:border-sky-500"
                }`}
            />
            {errors.displayName && (
              <p className="text-rose-400 text-[11px] mt-1.5 font-medium animate-in fade-in duration-150">
                {errors.displayName}
              </p>
            )}
          </div>

          <div>
            <label className="text-xs text-slate-400 mb-1 flex items-center gap-1 font-medium">
              <KeyRound className="w-3.5 h-3.5 text-sky-400" />
              <span>Bot Token {!editingChannelId && <span className="text-rose-500">*</span>}</span>
            </label>
            <input
              type="password"
              autoComplete="off"
              placeholder={editingChannelId ? "Để trống nếu giữ nguyên token hiện tại" : "123456789:AAE..."}
              value={botToken}
              onChange={(e) => {
                setBotToken(e.target.value);
                if (errors.botToken) setErrors((prev) => ({ ...prev, botToken: undefined }));
              }}
              className={`w-full bg-[#090a0d] border rounded-xl p-2.5 text-xs text-white outline-none transition font-mono ${errors.botToken
                ? "border-rose-500 focus:border-rose-500 ring-1 ring-rose-500/30 bg-rose-500/5"
                : "border-slate-800 focus:border-sky-500"
                }`}
            />
            {errors.botToken && (
              <p className="text-rose-400 text-[11px] mt-1.5 font-medium animate-in fade-in duration-150">
                {errors.botToken}
              </p>
            )}
            {editingChannelId && maskedBotToken && (
              <p className="text-[11px] text-slate-500 mt-1.5 font-mono">
                Token hiện tại: {maskedBotToken}
                {botUsername ? ` — @${botUsername}` : ""}
              </p>
            )}
            <p className="text-[11px] text-slate-500 mt-1.5 leading-relaxed">
              Nhắn <span className="font-mono text-slate-400">/newbot</span> cho{" "}
              <span className="font-mono text-slate-400">@BotFather</span> trên Telegram để tạo bot và lấy token.
              Mỗi bot là một kênh riêng, một workspace dùng được nhiều bot cùng lúc.
            </p>
          </div>

          <div>
            <label className="text-xs text-slate-400 mb-1 flex items-center gap-1">
              <Inbox className="w-3.5 h-3.5 text-sky-400" />
              <span>Hòm Thư Phòng Ban Tiếp Nhận</span>
            </label>
            <select
              value={targetInboxId}
              onChange={(e) => setTargetInboxId(e.target.value)}
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-sky-500"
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
              className="flex-1 py-2.5 bg-sky-500 hover:bg-sky-600 text-white text-xs font-semibold rounded-xl transition flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60"
            >
              {isSaving && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
              <span>{editingChannelId ? "Lưu Thay Đổi" : "Kết Nối Bot"}</span>
            </button>
          </div>

          <p className="text-[11px] text-slate-500 leading-relaxed border-t border-slate-800 pt-3">
            Khi lưu, hệ thống sẽ xác thực token với Telegram rồi đăng ký webhook. Token sai hoặc chưa cấu hình
            địa chỉ công khai thì kênh sẽ không được tạo và bạn sẽ thấy lý do cụ thể.
          </p>
        </div>
      </div>
    </div>
  );
}
