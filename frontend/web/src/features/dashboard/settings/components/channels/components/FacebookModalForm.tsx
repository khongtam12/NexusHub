"use client";

import { useEffect, useState } from "react";
import type { ReactNode } from "react";
import { Inbox, Loader2, MessageCircle, X } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { useAuthStore } from "@/stores/auth-store";
import { conversationService, TeamInboxItem } from "@/services/conversation.service";

interface FacebookModalFormProps {
  isOpen: boolean;
  editingChannelId: string | null;
  initialDisplayName: string;
  initialTargetInboxId?: string;
  initialPageId?: string;
  initialVerifyToken?: string;
  onClose: () => void;
  onSaveSuccess: (data: {
    displayName: string;
    pageAccessToken: string;
    pageId: string;
    appSecret: string;
    verifyToken: string;
    targetInboxId: string;
  }) => Promise<void>;
}

export function FacebookModalForm({
  isOpen,
  editingChannelId,
  initialDisplayName,
  initialTargetInboxId = "",
  initialPageId = "",
  initialVerifyToken = "",
  onClose,
  onSaveSuccess,
}: FacebookModalFormProps) {
  const user = useAuthStore((state) => state.user);
  const tenantId = user?.lastActiveTenantId;

  const [displayName, setDisplayName] = useState(initialDisplayName);
  const [pageId, setPageId] = useState(initialPageId);
  const [verifyToken, setVerifyToken] = useState(initialVerifyToken);
  const [targetInboxId, setTargetInboxId] = useState(initialTargetInboxId);
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxItem[]>([]);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    setDisplayName(initialDisplayName);
    setPageId(initialPageId);
    setVerifyToken(initialVerifyToken);
    setTargetInboxId(initialTargetInboxId);
  }, [editingChannelId, initialDisplayName, initialPageId, initialTargetInboxId, initialVerifyToken, isOpen]);

  useEffect(() => {
    if (tenantId && isOpen) {
      conversationService.getInboxesByTenant(tenantId)
        .then((data) => setTeamInboxes(data))
        .catch((err) => console.error("Failed to load team inboxes:", err));
    }
  }, [tenantId, isOpen]);

  if (!isOpen) return null;

  const handleSubmit = async () => {
    if (!editingChannelId) {
      setIsSaving(true);
      try {
        await onSaveSuccess({
          displayName: "",
          pageAccessToken: "",
          pageId: "",
          appSecret: "",
          verifyToken: "",
          targetInboxId,
        });
        onClose();
      } catch (err: unknown) {
        console.error("Failed to start Facebook OAuth:", err);
        const body = (err as { response?: { data?: unknown } })?.response?.data;
        const reason = typeof body === "string" ? body : (err as { message?: string })?.message;
        toast.error(typeof reason === "string" && reason ? reason : "Could not start Facebook OAuth.");
      } finally {
        setIsSaving(false);
      }
      return;
    }

    if (!displayName.trim()) {
      toast.warning("Please enter a channel name.");
      return;
    }

    setIsSaving(true);
    try {
      await onSaveSuccess({
        displayName: displayName.trim(),
        pageAccessToken: "",
        pageId,
        appSecret: "",
        verifyToken,
        targetInboxId,
      });
      onClose();
    } catch (err: unknown) {
      console.error("Failed to save Facebook channel:", err);
      const body = (err as { response?: { data?: unknown } })?.response?.data;
      const reason = typeof body === "string" ? body : (err as { message?: string })?.message;
      toast.error(typeof reason === "string" && reason ? reason : "Could not save Facebook channel.");
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 z-50 overflow-y-auto">
      <div className="bg-[#14151b] border border-slate-800 rounded-2xl max-w-lg w-full overflow-hidden shadow-2xl">
        <div className="p-6 space-y-4">
          <div className="flex items-center justify-between border-b border-slate-800 pb-3">
            <h3 className="font-bold text-sm text-white flex items-center gap-2">
              <MessageCircle className="w-4 h-4 text-blue-400" />
              <span>{editingChannelId ? "Edit Facebook Messenger Channel" : "Connect Facebook Messenger"}</span>
            </h3>
            <button type="button" onClick={onClose} className="text-slate-500 hover:text-slate-300 p-1 cursor-pointer">
              <X className="w-4 h-4" />
            </button>
          </div>

          {editingChannelId ? (
            <>
              <Field label="Channel Name" required value={displayName} onChange={setDisplayName} placeholder="Customer Support Page" />
              <ReadOnlyField label="Connected Page ID" value={pageId || "Not available"} mono />
              <p className="text-[11px] text-slate-500 leading-relaxed">
                Page identity and Facebook credentials are managed by OAuth. To connect a different Page, remove this
                channel and connect Facebook again.
              </p>
            </>
          ) : (
            <div className="rounded-2xl border border-blue-500/20 bg-blue-500/10 p-4 text-xs text-slate-300 leading-relaxed">
              Click continue to sign in with Facebook, choose the Page you want to connect, and let NexusHub create the
              Messenger channel automatically. No Page token needs to be copied manually.
            </div>
          )}

          <div>
            <label className="text-xs text-slate-400 mb-1 flex items-center gap-1">
              <Inbox className="w-3.5 h-3.5 text-blue-400" />
              <span>Target Team Inbox</span>
            </label>
            <select
              value={targetInboxId}
              onChange={(e) => setTargetInboxId(e.target.value)}
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-blue-500"
            >
              <option value="">Default Inbox</option>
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
              className="flex-1 py-2.5 bg-blue-500 hover:bg-blue-600 text-white text-xs font-semibold rounded-xl transition flex items-center justify-center gap-2 cursor-pointer disabled:opacity-60"
            >
              {isSaving && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
              <span>{editingChannelId ? "Save Changes" : "Continue with Facebook"}</span>
            </button>
          </div>

          <p className="text-[11px] text-slate-500 leading-relaxed border-t border-slate-800 pt-3">
            OAuth creates and refreshes Facebook channel credentials automatically.
          </p>
        </div>
      </div>
    </div>
  );
}

function ReadOnlyField({ label, value, mono = false }: { label: string; value: string; mono?: boolean }) {
  return (
    <div>
      <label className="text-xs text-slate-400 block mb-1 font-medium">{label}</label>
      <div className={`w-full bg-[#090a0d]/70 border border-slate-800 rounded-xl p-2.5 text-xs text-slate-400 ${mono ? "font-mono" : ""}`}>
        {value}
      </div>
    </div>
  );
}

function Field({
  label,
  required,
  value,
  onChange,
  placeholder,
  type = "text",
  mono = false,
  icon,
}: {
  label: string;
  required?: boolean;
  value: string;
  onChange: (value: string) => void;
  placeholder: string;
  type?: string;
  mono?: boolean;
  icon?: ReactNode;
}) {
  return (
    <div>
      <label className="text-xs text-slate-400 block mb-1 font-medium">
        <span className="inline-flex items-center gap-1">
          {icon}
          {label} {required && <span className="text-rose-500">*</span>}
        </span>
      </label>
      <input
        type={type}
        autoComplete="off"
        placeholder={placeholder}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        className={`w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none transition focus:border-blue-500 ${mono ? "font-mono" : ""}`}
      />
    </div>
  );
}
