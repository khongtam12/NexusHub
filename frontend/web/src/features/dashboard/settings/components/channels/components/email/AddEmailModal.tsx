"use client";

import { useEffect, useState } from "react";
import { Loader2, X } from "lucide-react";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { channelService } from "@/services/channel.service";
import { conversationService } from "@/services/conversation.service";

type MailProvider = "GMAIL" | "MICROSOFT_GRAPH";

type EmailChannelDraft = {
  displayName: string;
  targetInboxId: string;
  provider: MailProvider;
  email: string;
  replyTo: string;
  autoForwardEnabled: boolean;
  oauthConnectionId?: string;
  connectionStatus?: "DISCONNECTED" | "CONNECTING" | "CONNECTED";
  smtpHost?: string;
  smtpPort?: number;
  smtpUsername?: string;
  smtpPassword?: string;
};

type WorkspaceRecord = {
  id: string;
  name?: string;
};

type ProviderGuide = {
  title: string;
  summary: string;
  items: string[];
};

const EMAIL_DRAFT_STORAGE_PREFIX = "email_channel_draft";

const getDraftStorageKey = (tenantId: string) => `${EMAIL_DRAFT_STORAGE_PREFIX}:${tenantId}`;

const createDefaultDraft = (): EmailChannelDraft => ({
  displayName: "",
  targetInboxId: "",
  provider: "GMAIL",
  email: "",
  replyTo: "",
  autoForwardEnabled: true,
  connectionStatus: "DISCONNECTED",
});

const loadDraftFromSession = (tenantId: string): EmailChannelDraft => {
  if (typeof window === "undefined") {
    return createDefaultDraft();
  }

  try {
    const raw = window.sessionStorage.getItem(getDraftStorageKey(tenantId));
    if (!raw) {
      return createDefaultDraft();
    }

    const parsed = JSON.parse(raw) as Partial<EmailChannelDraft>;
    return {
      ...createDefaultDraft(),
      ...parsed,
      provider: parsed.provider === "MICROSOFT_GRAPH" ? "MICROSOFT_GRAPH" : "GMAIL",
      autoForwardEnabled: typeof parsed.autoForwardEnabled === "boolean" ? parsed.autoForwardEnabled : true,
      connectionStatus: parsed.connectionStatus || "DISCONNECTED",
    };
  } catch {
    return createDefaultDraft();
  }
};

const saveDraftToSession = (tenantId: string, draft: EmailChannelDraft) => {
  if (typeof window === "undefined") return;

  try {
    window.sessionStorage.setItem(getDraftStorageKey(tenantId), JSON.stringify(draft));
  } catch {
    // Ignore storage quota / browser restrictions.
  }
};

const clearDraftFromSession = (tenantId: string) => {
  if (typeof window === "undefined") return;

  try {
    window.sessionStorage.removeItem(getDraftStorageKey(tenantId));
  } catch {
    // Ignore storage cleanup failures.
  }
};

const providerGuides: Record<MailProvider, ProviderGuide> = {
  GMAIL: {
    title: "Gmail connect checklist",
    summary: "Use a shared mailbox or department mailbox, then sign in with OAuth and grant access.",
    items: [
      "Prepare the Gmail mailbox you want the inbox to use.",
      "Make sure the mailbox can be accessed by OAuth, not by the system account.",
      "Use the same mailbox email when replying so the customer sees the right sender.",
    ],
  },
  MICROSOFT_GRAPH: {
    title: "Microsoft 365 connect checklist",
    summary: "Connect the exact Microsoft mailbox that belongs to this inbox and grant Graph permissions.",
    items: [
      "Choose the Microsoft 365 mailbox for this team inbox.",
      "Sign in with the mailbox owner or an account that can grant consent.",
      "Confirm the mailbox is the one your agents should send from and reply with.",
    ],
  }
};

const buildEmailChannelConfig = (draft: EmailChannelDraft) => ({
  mailProvider: draft.provider,
  email: draft.email,
  mailboxEmail: draft.email,
  fromName: draft.displayName,
  replyTo: draft.replyTo || draft.email,
  targetInboxId: draft.targetInboxId,
  autoForwardEnabled: draft.autoForwardEnabled,
  oauthConnectionId: draft.oauthConnectionId,
  connectionStatus: draft.connectionStatus || "DISCONNECTED",
});

const getWorkspaceName = (tenantId: string) => {
  try {
    const raw = localStorage.getItem("workspaces");
    const activeId = localStorage.getItem("activeWorkspaceId") || tenantId;

    if (!raw) return "NAV";

    const list = JSON.parse(raw) as WorkspaceRecord[];
    const activeWs = list.find((w) => w.id === activeId);

    return activeWs?.name || "NAV";
  } catch {
    return "NAV";
  }
};

interface AddEmailModalProps {
  tenantId: string;
  onClose: () => void;
  onSuccess: () => void;
  oauthResult?: "success" | "error" | null;
  oauthProvider?: "GMAIL" | "MICROSOFT_GRAPH" | null;
  onConnected?: () => void;
}

export function AddEmailModal({ tenantId, onClose, onSuccess, oauthResult, oauthProvider, onConnected }: AddEmailModalProps) {
  const user = useAuthStore((s) => s.user);
  const userName = user?.firstName || user?.name || "Tam";
  const [workspaceName] = useState(() => getWorkspaceName(tenantId));
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [inboxes, setInboxes] = useState<{ id: string; name: string }[]>([]);
  const [form, setForm] = useState<EmailChannelDraft>(() => loadDraftFromSession(tenantId));
  const [connectionStatus, setConnectionStatus] = useState<"DISCONNECTED" | "CONNECTING" | "CONNECTED">(
    oauthResult === "success" ? "CONNECTED" : "DISCONNECTED"
  );

  useEffect(() => {
    if (oauthResult === "success") {
      setConnectionStatus("CONNECTED");
    }
    if (oauthResult === "error") {
      setConnectionStatus("DISCONNECTED");
    }
  }, [oauthResult]);
  useEffect(() => {
    saveDraftToSession(tenantId, form);
  }, [tenantId, form]);

  useEffect(() => {
    let mounted = true;
    conversationService.getInboxesByTenant(tenantId).then((data) => {
      if (mounted) setInboxes(data);
    });

    return () => {
      mounted = false;
    };
  }, [tenantId]);

  const isValidEmail = form.email.trim().length > 3 && form.email.includes("@");
  const previewSenderName = form.displayName.trim() || userName;
  const providerGuide = providerGuides[form.provider];

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();

    if (!form.email.trim()) {
      toast.error("Vui long nhap dia chi email");
      return;
    }

    const finalDisplayName = form.displayName.trim() || form.email.split("@")[0] || "Support";

    setIsSubmitting(true);
    try {
      await channelService.createChannel({
        tenantId,
        channelType: "EMAIL",
        displayName: finalDisplayName,
        targetInboxId: form.targetInboxId || undefined,
        config: buildEmailChannelConfig({
          ...form,
          displayName: finalDisplayName,
          replyTo: form.replyTo || form.email,
        }),
      });

      clearDraftFromSession(tenantId);
      toast.success("Đã thiết lập channel email thành công!");
      onSuccess();
      onClose();
    } catch {
      toast.error("Không thể kết nối thành công. Vui lòng thử lại.");
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleConnectMailbox = async () => {
    try {
      saveDraftToSession(tenantId, form);
      setConnectionStatus("CONNECTING");

      const result = await channelService.startMailboxOAuth(form.provider, {
        tenantId,
        displayName: form.displayName || form.email,
        redirectUri: `${window.location.origin}/dashboard/settings?tab=email`,
      });

      window.location.href = result.authUrl;
    } catch (error) {
      setConnectionStatus("DISCONNECTED");
      toast.error("Không thể khởi tạo OAuth kết nối mailbox. Vui lòng thử lại.");
      console.error("[AddEmailModal] startMailboxOAuth failed:", error);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/65 backdrop-blur-[2px] flex justify-end animate-in fade-in duration-200 select-none">
      <div className="w-full max-w-[500px] h-full bg-[#181A24] border-l border-[#2E313D] shadow-2xl flex flex-col justify-between p-8 overflow-y-auto animate-in slide-in-from-right duration-300">
        <div>
          <div className="flex items-center justify-between pb-6 border-b border-[#2E313D]/40">
            <h2 className="text-lg font-bold text-white tracking-tight">Add email address</h2>
            <button
              type="button"
              onClick={onClose}
              className="text-[#A1A3AF] hover:text-white p-1 rounded-lg hover:bg-white/5 transition cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          <form onSubmit={handleSubmit} id="add-email-form" className="space-y-6 pt-6">
            <div className="space-y-2">
              <h3 className="text-sm font-bold text-white tracking-tight">Your email address</h3>
              <p className="text-xs text-[#A1A3AF] leading-relaxed">
                Add the email address you want to use with NexusHub.
              </p>
              <input
                type="email"
                required
                placeholder="support@company.com"
                value={form.email}
                onChange={(e) => setForm((prev) => ({ ...prev, email: e.target.value }))}
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition shadow-inner"
              />
            </div>

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold text-white tracking-tight">Display name</h3>
                <span className="text-[11px] text-[#A1A3AF]">Optional</span>
              </div>
              <p className="text-xs text-[#A1A3AF] leading-relaxed">
                Custom name shown for this channel (e.g. Support Team).
              </p>
              <input
                type="text"
                placeholder="e.g. NexusHub Support"
                value={form.displayName}
                onChange={(e) => setForm((prev) => ({ ...prev, displayName: e.target.value }))}
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition shadow-inner"
              />
            </div>

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold text-white tracking-tight">Assign to Team Inbox</h3>
                <span className="text-[11px] text-[#A1A3AF]">Optional</span>
              </div>
              <p className="text-xs text-[#A1A3AF] leading-relaxed">
                Incoming emails will be routed to this inbox.
              </p>
              <select
                value={form.targetInboxId}
                onChange={(e) => setForm((prev) => ({ ...prev, targetInboxId: e.target.value }))}
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white focus:outline-none focus:border-[#F48A5B] transition"
              >
                <option value="">No inbox assigned</option>
                {inboxes.map((inbox) => (
                  <option key={inbox.id} value={inbox.id}>
                    {inbox.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold text-white tracking-tight">Mailbox provider</h3>
                <span className="text-[11px] text-[#A1A3AF]">Required</span>
              </div>
              <select
                value={form.provider}
                onChange={(e) =>
                  setForm((prev) => ({
                    ...prev,
                    provider: e.target.value as MailProvider,
                  }))
                }
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white focus:outline-none focus:border-[#F48A5B] transition"
              >
                <option value="GMAIL">Gmail</option>
                <option value="MICROSOFT_GRAPH">Microsoft 365</option>
                <option value="SMTP">SMTP Custom</option>
              </select>
            </div>

            <div className="rounded-xl border border-[#2E313D] bg-[#13151E] p-4 space-y-3">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <h3 className="text-sm font-bold text-white tracking-tight">Before you connect</h3>
                  <p className="text-xs text-[#A1A3AF] leading-relaxed mt-1">
                    {providerGuide.summary}
                  </p>
                </div>
                <span className="shrink-0 rounded-full border border-[#3A3E4B] bg-[#1A1D28] px-2.5 py-1 text-[10px] font-semibold uppercase tracking-[0.16em] text-[#F48A5B]">
                  {form.provider}
                </span>
              </div>

              <div className="space-y-2">
                {providerGuide.items.map((item) => (
                  <div key={item} className="flex items-start gap-2 text-xs text-[#C4C6D0] leading-relaxed">
                    <span className="mt-1 inline-flex h-4 w-4 items-center justify-center rounded-full bg-[#F48A5B]/15 text-[10px] font-bold text-[#F48A5B]">
                      •
                    </span>
                    <span>{item}</span>
                  </div>
                ))}
              </div>

              <div className="rounded-lg border border-dashed border-[#343846] bg-[#161925] px-3 py-2 text-[11px] text-[#9CA0AF] leading-relaxed">
                Tip: connect the mailbox that belongs to this team inbox, not the system sender mailbox.
                That keeps replies, audits, and inbox ownership consistent.
              </div>
            </div>

            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-white tracking-tight">Mailbox provider</h3>
              <span
                className={`text-[11px] px-2 py-1 rounded-full border ${connectionStatus === "CONNECTED"
                  ? "border-emerald-500/30 text-emerald-400 bg-emerald-500/10"
                  : connectionStatus === "CONNECTING"
                    ? "border-amber-500/30 text-amber-400 bg-amber-500/10"
                    : "border-slate-500/30 text-slate-400 bg-slate-500/10"
                  }`}
              >
                {connectionStatus === "CONNECTED"
                  ? "Connected"
                  : connectionStatus === "CONNECTING"
                    ? "Connecting"
                    : "Disconnected"}
              </span>
            </div>
            <button
              type="button"
              onClick={handleConnectMailbox}
              className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white hover:border-[#F48A5B] transition"
            >
              Connect mailbox via {form.provider === "GMAIL" ? "Google" : "Microsoft"}
            </button>


            <div className="rounded-xl border border-[#2E313D] bg-[#13151E] p-4 text-xs space-y-2">
              <div className="flex items-center gap-1.5 mb-3">
                <div className="w-2.5 h-2.5 rounded-full bg-[#353845]" />
                <div className="w-2.5 h-2.5 rounded-full bg-[#353845]" />
                <div className="w-2.5 h-2.5 rounded-full bg-[#353845]" />
              </div>

              <div className="space-y-1 text-[#C4C6D0]">
                <p className="font-mono">
                  <span className="font-semibold text-white">From:</span> {previewSenderName} from{" "}
                  {workspaceName} &lt;{form.email.trim() || ""}&gt;
                </p>
                <p className="font-mono text-[#8E92A2]">
                  <span className="font-semibold text-[#A1A3AF]">To:</span> Customer Name{" "}
                  &lt;customer@email.com&gt;
                </p>
              </div>
            </div>

            <div className="pt-2 space-y-3">
              <div className="flex items-center gap-3">
                <button
                  type="button"
                  role="switch"
                  aria-checked={form.autoForwardEnabled}
                  onClick={() =>
                    setForm((prev) => ({
                      ...prev,
                      autoForwardEnabled: !prev.autoForwardEnabled,
                    }))
                  }
                  className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${form.autoForwardEnabled ? "bg-[#F48A5B]" : "bg-[#2E313D]"
                    }`}
                >
                  <span
                    className={`pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow-sm transform transition duration-200 ease-in-out ${form.autoForwardEnabled ? "translate-x-4" : "translate-x-0"
                      }`}
                  />
                </button>
                <span
                  className="text-xs font-bold text-white select-none cursor-pointer"
                  onClick={() =>
                    setForm((prev) => ({
                      ...prev,
                      autoForwardEnabled: !prev.autoForwardEnabled,
                    }))
                  }
                >
                  Automatically forward emails from this address
                </span>
              </div>
            </div>
          </form>
        </div>

        <div className="pt-6 border-t border-[#2E313D]/40">
          <button
            type="submit"
            form="add-email-form"
            disabled={!isValidEmail || isSubmitting}
            className={`w-fit px-6 h-9 rounded-full text-xs font-semibold flex items-center justify-center gap-2 transition duration-200 ${isValidEmail
              ? "bg-[#F3F3F3] hover:bg-white text-[#17181E] shadow-sm cursor-pointer"
              : "bg-[#2B2E3A] text-[#757989] cursor-not-allowed"
              }`}
          >
            {isSubmitting && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
            <span>Start setup for this address</span>
          </button>
        </div>
      </div>
    </div>
  );
}
