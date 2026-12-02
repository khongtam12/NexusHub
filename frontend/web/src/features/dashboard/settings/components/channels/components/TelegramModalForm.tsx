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
        .catch((err) => console.error("Failed to load Team Inboxes:", err));
    }
  }, [tenantId, isOpen]);

  if (!isOpen) return null;

  const handleSubmit = async () => {
    const newErrors: { displayName?: string; botToken?: string } = {};

    if (!displayName.trim()) {
      newErrors.displayName = "Please enter an internal channel name.";
    }
    if (!editingChannelId && !botToken.trim()) {
      newErrors.botToken = "Please paste the Bot Token from @BotFather.";
    }

    if (Object.keys(newErrors).length > 0) {
      setErrors(newErrors);
      toast.warning("Please fill in all required fields.");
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
      console.error("Failed to save Telegram channel:", err);
      const body = (err as { response?: { data?: unknown } })?.response?.data;
      const reason = typeof body === "string" ? body : (err as { message?: string })?.message;
      toast.error(typeof reason === "string" && reason ? reason : "Failed to save channel. Please try again.");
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
              <span>{editingChannelId ? "Edit Telegram Channel" : "Connect Telegram Bot"}</span>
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
              Internal Channel Name <span className="text-rose-500">*</span>
            </label>
            <input
              type="text"
              placeholder="e.g. Customer Support Bot"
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
              placeholder={editingChannelId ? "Leave blank to keep the current token" : "123456789:AAE..."}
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
                Current token: {maskedBotToken}
                {botUsername ? ` — @${botUsername}` : ""}
              </p>
            )}
            <p className="text-[11px] text-slate-500 mt-1.5 leading-relaxed">
              Send <span className="font-mono text-slate-400">/newbot</span> to{" "}
              <span className="font-mono text-slate-400">@BotFather</span> on Telegram to create a bot and get your
              token. Each bot is a separate channel, and one workspace can use multiple bots at once.
            </p>
          </div>

          <div>
            <label className="text-xs text-slate-400 mb-1 flex items-center gap-1">
              <Inbox className="w-3.5 h-3.5 text-sky-400" />
              <span>Target Team Inbox</span>
            </label>
            <select
              value={targetInboxId}
              onChange={(e) => setTargetInboxId(e.target.value)}
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-sky-500"
            >
              <option value="">-- Default (General / Unassigned Inbox) --</option>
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
              Cancel
            </button>
            <button
              type="button"
              onClick={handleSubmit}
              disabled={isSaving}
              className="flex-1 py-2.5 bg-sky-500 hover:bg-sky-600 text-white text-xs font-semibold rounded-xl transition flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60"
            >
              {isSaving && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
              <span>{editingChannelId ? "Save Changes" : "Connect Bot"}</span>
            </button>
          </div>

          <p className="text-[11px] text-slate-500 leading-relaxed border-t border-slate-800 pt-3">
            When saved, the system verifies the token with Telegram and registers the webhook. If the token is invalid
            or the public URL is not configured, the channel will not be created and you will see the exact reason.
          </p>
        </div>
      </div>
    </div>
  );
}
