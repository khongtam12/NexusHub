"use client";

import React, { useState, useEffect } from "react";
import {
  conversationService,
  TeamInboxDetail,
  InboxDeactivationImpact,
} from "@/services/conversation.service";

interface DeactivateInboxModalProps {
  isOpen: boolean;
  inbox: TeamInboxDetail | null;
  onClose: () => void;
  onSuccess: () => void;
}

export const DeactivateInboxModal: React.FC<DeactivateInboxModalProps> = ({
  isOpen,
  inbox,
  onClose,
  onSuccess,
}) => {
  const [impact, setImpact] = useState<InboxDeactivationImpact | null>(null);
  const [isLoadingImpact, setIsLoadingImpact] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [transferOpenConvs, setTransferOpenConvs] = useState(true);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    if (isOpen && inbox) {
      setIsLoadingImpact(true);
      setErrorMessage(null);
      setTransferOpenConvs(true);
      conversationService
        .getDeactivationImpact(inbox.id)
        .then((res) => {
          setImpact(res);
        })
        .catch((err) => {
          console.error("Failed to load deactivation impact:", err);
          setErrorMessage(
            err.response?.data?.message ||
              "Không thể kiểm tra dữ liệu tác động của hòm thư."
          );
        })
        .finally(() => {
          setIsLoadingImpact(false);
        });
    } else {
      setImpact(null);
      setErrorMessage(null);
    }
  }, [isOpen, inbox]);

  if (!isOpen || !inbox) return null;

  const isDefault = Boolean(impact?.isDefault ?? (impact as any)?.default ?? inbox.isDefault ?? (inbox as any)?.default);
  const openCount = impact?.openConversationCount ?? 0;
  const mappedCount = impact?.mappedChannelCount ?? 0;
  const defaultName = impact?.defaultInboxName || "Hòm thư mặc định";
  const canDeactivate = !isDefault && (openCount === 0 || transferOpenConvs);

  const handleConfirm = async () => {
    if (!canDeactivate || isSubmitting) return;

    try {
      setIsSubmitting(true);
      setErrorMessage(null);
      await conversationService.toggleInboxStatus(inbox.id, {
        isArchived: true,
        transferOpenConversations: openCount > 0 ? transferOpenConvs : false,
      });
      onSuccess();
      onClose();
    } catch (err: any) {
      console.error("Failed to deactivate inbox:", err);
      setErrorMessage(
        err.response?.data?.message ||
          "Không thể vô hiệu hóa hòm thư. Vui lòng thử lại sau."
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 animate-fade-in select-none font-sans">
      <div className="w-full max-w-md rounded-2xl border border-white/10 bg-[#1e212b] p-6 shadow-2xl space-y-4 text-slate-100">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-white/10 pb-3">
          <div className="space-y-0.5">
            <h3 className="text-sm md:text-base font-bold text-white">
              {isDefault ? "Không thể vô hiệu hóa" : "Vô hiệu hóa hòm thư"}
            </h3>
            <p className="text-xs text-slate-400">
              Phòng ban: <span className="font-semibold text-slate-200">{inbox.name}</span>
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            className="text-slate-400 hover:text-white transition text-sm"
          >
            ✕
          </button>
        </div>

        {/* Content */}
        {isLoadingImpact ? (
          <div className="py-6 text-center text-xs text-slate-400">
            Đang kiểm tra tác động...
          </div>
        ) : isDefault ? (
          /* Case 1: Default Inbox Protection */
          <div className="space-y-3">
            <div className="rounded-xl border border-amber-500/20 bg-amber-500/10 p-3.5 text-xs text-amber-200 leading-relaxed space-y-1.5">
              <p className="font-semibold text-amber-300">
                Hòm thư mặc định được bảo vệ
              </p>
              <p className="text-slate-300">
                Đây là hòm thư tiếp nhận chính và là điểm chuyển hướng dự phòng của toàn bộ hệ thống.
              </p>
              <p className="text-slate-400 text-[11px]">
                Để vô hiệu hóa, vui lòng đặt một hòm thư khác làm <strong>Mặc định</strong> trước.
              </p>
            </div>
          </div>
        ) : (
          /* Case 2: Regular Inbox */
          <div className="space-y-3 text-xs">
            <p className="text-slate-300 leading-relaxed">
              Bạn có chắc chắn muốn vô hiệu hóa hòm thư này không?
              {mappedCount > 0 && (
                <>
                  {" "}Tin nhắn mới từ <strong className="text-white">{mappedCount} kênh liên kết</strong> sẽ tự động chuyển hướng về <strong className="text-slate-200">{defaultName}</strong>.
                </>
              )}
            </p>

            {/* Conversation Status & Option */}
            {openCount > 0 ? (
              <div className="rounded-xl border border-white/10 bg-[#161822] p-3.5 space-y-2.5">
                <div className="flex items-center justify-between text-xs">
                  <span className="text-slate-400">Hội thoại đang mở:</span>
                  <span className="font-bold text-amber-400">{openCount} cuộc trò chuyện</span>
                </div>

                <label className="flex items-start gap-2.5 cursor-pointer pt-2 border-t border-white/5">
                  <input
                    type="checkbox"
                    checked={transferOpenConvs}
                    onChange={(e) => setTransferOpenConvs(e.target.checked)}
                    className="mt-0.5 h-4 w-4 rounded border-white/20 bg-[#1e212b] text-indigo-600 focus:ring-0 focus:outline-none"
                  />
                  <div className="text-xs space-y-0.5">
                    <span className="font-semibold text-white">
                      Chuyển toàn bộ hội thoại sang {defaultName}
                    </span>
                    <p className="text-[11px] text-slate-400 leading-relaxed">
                      Nhân viên hòm thư mặc định sẽ tiếp tục xử lý các hội thoại này.
                    </p>
                  </div>
                </label>

                {!transferOpenConvs && (
                  <p className="text-[11px] text-rose-400 pt-1 border-t border-white/5 leading-relaxed">
                    ⚠️ Bạn cần giải quyết (Resolve) hết {openCount} cuộc trò chuyện trước khi có thể vô hiệu hóa.
                  </p>
                )}
              </div>
            ) : (
              <div className="rounded-xl border border-white/10 bg-[#161822] p-3 text-xs text-slate-400 flex items-center justify-between">
                <span>Hội thoại đang mở:</span>
                <span className="text-emerald-400 font-semibold">0 (An toàn để vô hiệu hóa)</span>
              </div>
            )}

            {/* Error Message */}
            {errorMessage && (
              <div className="rounded-lg bg-rose-500/10 border border-rose-500/20 p-2.5 text-xs text-rose-300">
                {errorMessage}
              </div>
            )}
          </div>
        )}

        {/* Footer */}
        <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-white/10">
          <button
            type="button"
            onClick={onClose}
            disabled={isSubmitting}
            className="rounded-full bg-[#2a2d3a] px-4 py-1.5 text-xs font-semibold text-slate-300 hover:bg-white/10 transition border border-white/10 disabled:opacity-50"
          >
            {isDefault ? "Đóng" : "Hủy"}
          </button>

          {!isDefault && (
            <button
              type="button"
              onClick={handleConfirm}
              disabled={!canDeactivate || isSubmitting}
              className="rounded-full bg-rose-600 hover:bg-rose-500 disabled:opacity-40 disabled:cursor-not-allowed px-4 py-1.5 text-xs font-bold text-white transition shadow"
            >
              {isSubmitting ? "Đang xử lý..." : "Vô hiệu hóa"}
            </button>
          )}
        </div>
      </div>
    </div>
  );
};
