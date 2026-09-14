"use client";

import { useEffect, useState } from "react";
import { Loader2, X } from "lucide-react";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { channelService } from "@/services/channel.service";
import { conversationService } from "@/services/conversation.service";

type MailProvider = "GMAIL" | "MICROSOFT_GRAPH" | "IMAP" | "SMTP";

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
  smtpSslEnabled?: boolean;
  smtpStartTlsEnabled?: boolean;
  imapHost?: string;
  imapPort?: number;
  imapUsername?: string;
  imapPassword?: string;
  imapFolder?: string;
  imapSslEnabled?: boolean;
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

type ImapProviderKey = "GMAIL" | "MICROSOFT_365" | "ZOHO" | "YAHOO" | "CUSTOM";

type ImapProviderPreset = {
  key: ImapProviderKey;
  label: string;
  host: string;
  port: number;
  folder: string;
  sslEnabled: boolean;
  hostHint: string;
  passwordTitle: string;
  passwordSteps: string[];
  passwordNote: string;
};

type SmtpSettings = {
  host: string;
  port: number;
  sslEnabled: boolean;
  startTlsEnabled: boolean;
};

const EMAIL_DRAFT_STORAGE_PREFIX = "email_channel_draft";

const getDraftStorageKey = (tenantId: string) => `${EMAIL_DRAFT_STORAGE_PREFIX}:${tenantId}`;

const createDefaultDraft = (): EmailChannelDraft => ({
  displayName: "",
  targetInboxId: "",
  provider: "IMAP",
  email: "",
  replyTo: "",
  autoForwardEnabled: true,
  connectionStatus: "DISCONNECTED",
  imapHost: "imap.gmail.com",
  imapPort: 993,
  imapFolder: "INBOX",
  imapSslEnabled: true,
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
      provider: "IMAP",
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
  },
  IMAP: {
    title: "IMAP connect checklist",
    summary: "Use IMAP credentials for the department mailbox so this inbox can poll incoming emails.",
    items: [
      "Use the mailbox address that belongs to this department inbox.",
      "Use an app password if the provider requires two-step verification.",
      "Confirm the IMAP folder is correct, usually INBOX.",
    ],
  },
  SMTP: {
    title: "SMTP setup checklist",
    summary: "SMTP is for sending email. Use IMAP or Gmail API if you want to pull incoming emails.",
    items: [
      "Use SMTP only for outbound replies.",
      "Use IMAP or Gmail API for incoming email sync.",
      "Keep sender credentials separate from the system mailbox.",
    ],
  },
};

const imapProviderPresets: Record<ImapProviderKey, ImapProviderPreset> = {
  GMAIL: {
    key: "GMAIL",
    label: "Gmail",
    host: "imap.gmail.com",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint: "Gmail IMAP usually uses imap.gmail.com, port 993, SSL on.",
    passwordTitle: "Gmail app password steps",
    passwordSteps: [
      "Open Google Account Security for the mailbox you want to connect.",
      "Turn on 2-Step Verification if it is not enabled yet.",
      "Open App Passwords and create one named NexusHub IMAP.",
      "Paste the 16-character app password here. Remove spaces if Google displays spaces.",
    ],
    passwordNote: "Do not use the normal Google login password for Gmail IMAP. Gmail usually requires an app password.",
  },
  MICROSOFT_365: {
    key: "MICROSOFT_365",
    label: "Microsoft 365",
    host: "outlook.office365.com",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint: "Microsoft 365 IMAP usually uses outlook.office365.com, port 993, SSL on.",
    passwordTitle: "Microsoft 365 password guidance",
    passwordSteps: [
      "Ask the Microsoft 365 admin whether IMAP basic authentication is enabled for this mailbox.",
      "If basic auth is allowed, use the mailbox email as username and the app password or admin-provided mailbox password.",
      "If the organization blocks password login, connect this mailbox with Microsoft Graph instead.",
    ],
    passwordNote: "For Microsoft 365, Microsoft Graph is the safer long-term option because many tenants disable IMAP password login.",
  },
  ZOHO: {
    key: "ZOHO",
    label: "Zoho",
    host: "imap.zoho.com",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint: "Zoho usually uses imap.zoho.com, port 993, SSL on. Some regions use a different Zoho host.",
    passwordTitle: "Zoho app password guidance",
    passwordSteps: [
      "Open the Zoho account security settings for the mailbox.",
      "If two-factor authentication is enabled, create an app-specific password.",
      "Use the full mailbox email as username and paste the app password here.",
    ],
    passwordNote: "For Zoho Workplace accounts, the admin can restrict IMAP or app passwords. Ask the mail admin if login fails.",
  },
  YAHOO: {
    key: "YAHOO",
    label: "Yahoo",
    host: "imap.mail.yahoo.com",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint: "Yahoo usually uses imap.mail.yahoo.com, port 993, SSL on.",
    passwordTitle: "Yahoo app password guidance",
    passwordSteps: [
      "Open Yahoo Account Security for the mailbox.",
      "Find Generate app password and create one for NexusHub IMAP.",
      "Use the full Yahoo email as username and paste the generated app password here.",
    ],
    passwordNote: "Yahoo commonly rejects the normal account password for IMAP clients. Use the generated app password.",
  },
  CUSTOM: {
    key: "CUSTOM",
    label: "Custom",
    host: "",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint: "For another provider, copy the IMAP host, port, SSL setting, and folder from their mail client setup guide.",
    passwordTitle: "Custom provider password guidance",
    passwordSteps: [
      "Search the provider's help center for IMAP settings and app password.",
      "Ask the company mail admin whether IMAP is enabled for this mailbox.",
      "Use an app password if the provider supports it. Otherwise use the mailbox password only if the provider explicitly allows it.",
    ],
    passwordNote: "Each provider handles app passwords differently, so the safest instruction is to follow that provider's IMAP/app-password guide.",
  },
};

const imapProviderOrder: ImapProviderKey[] = ["GMAIL", "MICROSOFT_365", "ZOHO", "YAHOO", "CUSTOM"];

const detectImapProvider = (host?: string): ImapProviderKey => {
  const normalizedHost = (host || "").trim().toLowerCase();

  if (!normalizedHost) return "CUSTOM";
  if (normalizedHost.includes("gmail.com") || normalizedHost.includes("googlemail.com")) return "GMAIL";
  if (
    normalizedHost.includes("office365.com") ||
    normalizedHost.includes("outlook.com") ||
    normalizedHost.includes("hotmail.com") ||
    normalizedHost.includes("live.com")
  ) {
    return "MICROSOFT_365";
  }
  if (normalizedHost.includes("zoho")) return "ZOHO";
  if (normalizedHost.includes("yahoo")) return "YAHOO";

  return "CUSTOM";
};

const inferSmtpSettings = (host?: string): SmtpSettings | null => {
  const provider = detectImapProvider(host);

  switch (provider) {
    case "GMAIL":
      return { host: "smtp.gmail.com", port: 587, sslEnabled: false, startTlsEnabled: true };
    case "MICROSOFT_365":
      return { host: "smtp.office365.com", port: 587, sslEnabled: false, startTlsEnabled: true };
    case "ZOHO":
      return { host: "smtp.zoho.com", port: 587, sslEnabled: false, startTlsEnabled: true };
    case "YAHOO":
      return { host: "smtp.mail.yahoo.com", port: 587, sslEnabled: false, startTlsEnabled: true };
    default:
      return null;
  }
};

const buildEmailChannelConfig = (draft: EmailChannelDraft) => ({
  mailProvider: "IMAP" as const,
  email: draft.email,
  mailboxEmail: draft.email,
  fromName: draft.displayName,
  replyTo: draft.replyTo || draft.email,
  targetInboxId: draft.targetInboxId,
  autoForwardEnabled: draft.autoForwardEnabled,
  oauthConnectionId: draft.oauthConnectionId,
  connectionStatus: draft.connectionStatus || "DISCONNECTED",
  imapHost: draft.imapHost,
  imapPort: draft.imapPort,
  imapUsername: draft.email,
  imapFolder: draft.imapFolder,
  imapSslEnabled: draft.imapSslEnabled,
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
  oauthErrorMessage?: string | null;
}

export function AddEmailModal({
  tenantId,
  onClose,
  onSuccess,
  oauthResult,
  oauthProvider,
  oauthErrorMessage,
}: AddEmailModalProps) {
  const user = useAuthStore((s) => s.user);
  const userName = user?.firstName || user?.name || "Tam";
  const [workspaceName] = useState(() => getWorkspaceName(tenantId));
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [inboxes, setInboxes] = useState<{ id: string; name: string }[]>([]);
  const [form, setForm] = useState<EmailChannelDraft>(() => loadDraftFromSession(tenantId));
  const [isPasswordGuideOpen, setIsPasswordGuideOpen] = useState(false);
  const [localConnectionStatus, setLocalConnectionStatus] = useState<"DISCONNECTED" | "CONNECTING" | "CONNECTED">("DISCONNECTED");
  const connectionStatus =
    oauthResult === "success"
      ? "CONNECTED"
      : oauthResult === "error"
        ? "DISCONNECTED"
        : localConnectionStatus === "CONNECTED" || form.connectionStatus === "CONNECTED"
          ? "CONNECTED"
          : localConnectionStatus;

  useEffect(() => {
    if (oauthResult === "success") {
      setForm((prev) => ({
        ...prev,
        connectionStatus: "CONNECTED",
        ...(oauthProvider ? { provider: oauthProvider } : {}),
      }));
    }
  }, [oauthResult, oauthProvider]);
  useEffect(() => {
    saveDraftToSession(tenantId, form);
  }, [tenantId, form]);

  useEffect(() => {
    if (oauthResult === "error") {
      toast.error(
        oauthErrorMessage ||
        "Cannot connect to the mailbox. Please try again."
      );
    }
  }, [oauthResult, oauthErrorMessage]);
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
  const providerGuide = providerGuides.IMAP;
  const isImapProvider = true;
  const imapProviderKey = detectImapProvider(form.imapHost);
  const imapProviderPreset = imapProviderPresets[imapProviderKey];
  const inferredSmtpSettings = inferSmtpSettings(form.imapHost);

  const applyImapPreset = (preset: ImapProviderPreset) => {
    setForm((prev) => ({
      ...prev,
      imapHost: preset.key === "CUSTOM" ? prev.imapHost || "" : preset.host,
      imapPort: preset.port,
      imapFolder: prev.imapFolder || preset.folder,
      imapSslEnabled: preset.sslEnabled,
    }));
    setIsPasswordGuideOpen(true);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();

    const email = form.email.trim().toLowerCase();
    const replyTo = form.replyTo.trim().toLowerCase();
    const emailPattern = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

    if (!emailPattern.test(email)) {
      toast.error("Please enter a valid mailbox email address.");
      return;
    }
    if (!form.targetInboxId.trim()) {
      toast.error("Please select a Team Inbox for this channel.");
      return;
    }
    if (replyTo && !emailPattern.test(replyTo)) {
      toast.error("Please enter a valid reply-to email address.");
      return;
    }
    if (connectionStatus !== "CONNECTED") {
      toast.error("Please connect the mailbox before creating the channel.");
      return;
    }
    const port = Number(form.imapPort);
    if (!form.imapHost?.trim()) {
      toast.error("Please enter the IMAP host.");
      return;
    }
    if (!Number.isInteger(port) || port < 1 || port > 65535) {
      toast.error("IMAP port must be a number between 1 and 65535.");
      return;
    }
    if (!form.imapPassword?.trim()) {
      toast.error("Please enter the IMAP password or app password.");
      return;
    }
    if (!form.imapFolder?.trim()) {
      toast.error("Please enter the IMAP folder.");
      return;
    }

    if (!form.displayName.trim() && !email.split("@")[0]) {
      toast.error("Please enter a display name.");
      return;
    }

    const finalDisplayName = form.displayName.trim() || email.split("@")[0] || "Support";

    setIsSubmitting(true);
    try {
      await channelService.createChannel({
        tenantId,
        channelType: "EMAIL",
        displayName: finalDisplayName,
        targetInboxId: form.targetInboxId,
        config: buildEmailChannelConfig({
          ...form,
          email,
          displayName: finalDisplayName,
          replyTo: replyTo || email,
          connectionStatus: "CONNECTED",
        }),
      });

      clearDraftFromSession(tenantId);
      toast.success("Email channel setup completed successfully!");
      onSuccess();
      onClose();
    } catch (error) {
      toast.error(
        error instanceof ApiError
          ? error.message
          : "Unable to create the email channel. Please try again."
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleConnectMailbox = async () => {
    try {
      saveDraftToSession(tenantId, form);
      setLocalConnectionStatus("CONNECTING");

      if (form.provider === "IMAP") {
        if (!form.email.trim() || !form.imapHost?.trim() || !form.imapPassword?.trim()) {
          setLocalConnectionStatus("DISCONNECTED");
          toast.error("Please enter the mailbox email, IMAP host, and password.");
          return;
        }

        const smtpHost = inferredSmtpSettings?.host || form.smtpHost?.trim();
        const smtpPort = inferredSmtpSettings?.port || form.smtpPort || 587;
        const smtpUsername = form.smtpUsername?.trim() || form.email.trim();
        const smtpPassword = form.smtpPassword || form.imapPassword;
        const smtpSslEnabled = inferredSmtpSettings?.sslEnabled ?? form.smtpSslEnabled ?? false;
        const smtpStartTlsEnabled = inferredSmtpSettings?.startTlsEnabled ?? form.smtpStartTlsEnabled ?? true;

        if (!smtpHost || !smtpPassword?.trim()) {
          setLocalConnectionStatus("DISCONNECTED");
          toast.error("Please fill Advanced SMTP settings for this custom mail server.");
          return;
        }

        await channelService.connectImapMailbox({
          tenantId,
          mailboxEmail: form.email.trim(),
          displayName: form.displayName || form.email,
          imapHost: form.imapHost.trim(),
          imapPort: form.imapPort || 993,
          imapUsername: form.email.trim(),
          imapPassword: form.imapPassword,
          imapFolder: form.imapFolder?.trim() || "INBOX",
          imapSslEnabled: form.imapSslEnabled ?? true,
          smtpHost,
          smtpPort,
          smtpUsername,
          smtpPassword,
          smtpSslEnabled,
          smtpStartTlsEnabled,
        });

        setLocalConnectionStatus("CONNECTED");
        setForm((prev) => ({ ...prev, connectionStatus: "CONNECTED" }));
        toast.success("IMAP mailbox connected successfully.");
        return;
      }

      if (form.provider !== "GMAIL" && form.provider !== "MICROSOFT_GRAPH") {
        setLocalConnectionStatus("DISCONNECTED");
        toast.error("This provider doesn't support connecting to inbound mailboxes yet.");
        return;
      }

      const result = await channelService.startMailboxOAuth(form.provider, {
        tenantId,
        displayName: form.displayName || form.email,
        redirectUri: `${window.location.origin}/dashboard/settings?tab=email`,
      });

      window.location.href = result.authUrl;
    } catch (error) {
      setLocalConnectionStatus("DISCONNECTED");
      toast.error(
        error instanceof ApiError
          ? error.message
          : form.provider === "IMAP"
            ? "Cannot connect to this IMAP mailbox. Please check host, port, username, password, and SSL."
            : "Cannot initialize OAuth to connect to the mailbox. Please try again."
      );
      console.error("[AddEmailModal] handleConnectMailbox failed:", error);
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
                <span className="text-[11px] text-[#F48A5B]">Required</span>
              </div>
              <p className="text-xs text-[#A1A3AF] leading-relaxed">
                Incoming emails will be routed to this inbox.
              </p>
              <select
                value={form.targetInboxId}
                onChange={(e) => setForm((prev) => ({ ...prev, targetInboxId: e.target.value }))}
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white focus:outline-none focus:border-[#F48A5B] transition"
              >
                <option value="">Select a Team Inbox</option>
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
              <div className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white">
                IMAP
              </div>
            </div>

            {isImapProvider && (
              <div className="rounded-xl border border-[#2E313D] bg-[#13151E] p-4 space-y-4">
                <div>
                  <h3 className="text-sm font-bold text-white tracking-tight">IMAP connection</h3>
                  <p className="text-xs text-[#A1A3AF] leading-relaxed mt-1">
                    Configure the department mailbox that this inbox should poll.
                  </p>
                </div>

                <div className="rounded-lg border border-[#343846] bg-[#181A24] px-3 py-3 text-[11px] text-[#A1A3AF] leading-relaxed space-y-2">
                  <p className="font-semibold text-white">Where to find these values</p>
                  <p>
                    Use the IMAP settings from your email provider or company mail admin. The username is usually the full mailbox email address.
                  </p>
                  <p>
                    Pick a common provider below to fill host and port automatically. If your provider is different, choose Custom and copy the IMAP settings from that provider.
                  </p>
                  <p>
                    App-password steps are different for each provider, so the password guide will change based on the host you enter.
                  </p>
                </div>

                <div className="grid grid-cols-1 gap-3">
                  <div className="flex flex-wrap gap-2">
                    {imapProviderOrder.map((key) => {
                      const preset = imapProviderPresets[key];
                      const isActive = imapProviderKey === key;

                      return (
                        <button
                          key={preset.key}
                          type="button"
                          onClick={() => applyImapPreset(preset)}
                          className={`rounded-full border px-3 py-1.5 text-[11px] font-semibold transition ${isActive
                            ? "border-[#F48A5B] bg-[#F48A5B]/15 text-[#FFB08E]"
                            : "border-[#343846] bg-[#181A24] text-[#A1A3AF] hover:border-[#F48A5B]/70 hover:text-white"
                            }`}
                        >
                          {preset.label}
                        </button>
                      );
                    })}
                  </div>

                  <input
                    type="text"
                    placeholder="IMAP host, e.g. imap.gmail.com"
                    value={form.imapHost || ""}
                    onChange={(e) => setForm((prev) => ({ ...prev, imapHost: e.target.value }))}
                    className="w-full bg-[#181A24] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                  />
                  <p className="-mt-1 text-[11px] text-[#858A9A]">
                    {imapProviderPreset.hostHint}
                  </p>
                  <p className="hidden">
                    The incoming mail server is provided by your email provider, for example imap.gmail.com for Gmail.
                  </p>

                  <div className="grid grid-cols-[1fr_110px] gap-3">
                    <input
                      type="text"
                      aria-label="IMAP username"
                      value={form.email.trim()}
                      readOnly
                      className="w-full bg-[#181A24] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-slate-400 focus:outline-none focus:border-[#F48A5B] transition"
                    />
                    <input
                      type="number"
                      min={1}
                      placeholder="993"
                      value={form.imapPort || 993}
                      onChange={(e) =>
                        setForm((prev) => ({
                          ...prev,
                          imapPort: Number(e.target.value) || 993,
                        }))
                      }
                      className="w-full bg-[#181A24] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                    />
                  </div>
                  <p className="-mt-1 text-[11px] text-[#858A9A]">
                    The username is usually the full mailbox email address. The standard secure IMAP port is 993.
                  </p>

                  <div className="space-y-2">
                    <div className="flex items-center justify-between gap-3">
                      <label className="text-xs font-semibold text-white">Password or app password</label>
                      <button
                        type="button"
                        onClick={() => setIsPasswordGuideOpen((open) => !open)}
                        className="text-[11px] font-semibold text-[#F48A5B] hover:text-[#FFB08E] transition"
                      >
                        {isPasswordGuideOpen ? "Hide guide" : "How to get it"}
                      </button>
                    </div>
                    <input
                      type="password"
                      placeholder="Password or app password"
                      value={form.imapPassword || ""}
                      onFocus={() => setIsPasswordGuideOpen(true)}
                      onChange={(e) => setForm((prev) => ({ ...prev, imapPassword: e.target.value }))}
                      className="w-full bg-[#181A24] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                    />
                    <p className="text-[11px] text-[#858A9A]">
                      Prefer an app password for Gmail, Yahoo, and Zoho. Avoid using the main login password when app passwords are available.
                    </p>

                    {isPasswordGuideOpen && (
                      <div className="rounded-lg border border-[#3A3E4B] bg-[#181A24] px-3 py-3 text-[11px] text-[#A1A3AF] leading-relaxed space-y-2">
                        <p className="font-semibold text-white">{imapProviderPreset.passwordTitle}</p>
                        {imapProviderPreset.passwordSteps.map((step, index) => (
                          <p key={step}>{index + 1}. {step}</p>
                        ))}
                        <p className="border-t border-[#2E313D] pt-2">
                          {imapProviderPreset.passwordNote}
                        </p>
                      </div>
                    )}
                  </div>

                  <input
                    type="text"
                    placeholder="Folder, e.g. INBOX"
                    value={form.imapFolder || ""}
                    onChange={(e) => setForm((prev) => ({ ...prev, imapFolder: e.target.value }))}
                    className="w-full bg-[#181A24] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                  />
                  <p className="-mt-1 text-[11px] text-[#858A9A]">
                    The folder to sync into the system. Most mailboxes use INBOX.
                  </p>

                  <label className="flex items-center gap-3 text-xs font-semibold text-white">
                    <button
                      type="button"
                      role="switch"
                      aria-checked={form.imapSslEnabled ?? true}
                      onClick={() =>
                        setForm((prev) => {
                          const nextSslEnabled = !(prev.imapSslEnabled ?? true);
                          const currentPort = prev.imapPort || 993;
                          const shouldUseDefaultPort = currentPort === 993 || currentPort === 143;

                          return {
                            ...prev,
                            imapSslEnabled: nextSslEnabled,
                            imapPort: shouldUseDefaultPort ? (nextSslEnabled ? 993 : 143) : currentPort,
                          };
                        })
                      }
                      className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${form.imapSslEnabled ?? true ? "bg-[#F48A5B]" : "bg-[#2E313D]"
                        }`}
                    >
                      <span
                        className={`pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow-sm transform transition duration-200 ease-in-out ${form.imapSslEnabled ?? true ? "translate-x-4" : "translate-x-0"
                          }`}
                      />
                    </button>
                    Use SSL
                  </label>

                  {inferredSmtpSettings ? (
                    <div className="rounded-lg border border-[#343846] bg-[#181A24] px-3 py-3 text-[11px] text-[#A1A3AF] leading-relaxed">
                      <p className="font-semibold text-white">SMTP sending will use</p>
                      <p>
                        {inferredSmtpSettings.host}:{inferredSmtpSettings.port}{" "}
                        {inferredSmtpSettings.startTlsEnabled ? "STARTTLS" : inferredSmtpSettings.sslEnabled ? "SSL" : ""}
                      </p>
                      <p>The mailbox email and app password are reused for sending replies.</p>
                    </div>
                  ) : (
                    <div className="rounded-xl border border-[#3A3E4B] bg-[#181A24] p-4 space-y-3">
                      <div>
                        <h3 className="text-sm font-bold text-white tracking-tight">Advanced SMTP settings</h3>
                        <p className="text-[11px] text-[#A1A3AF] leading-relaxed mt-1">
                          Required for custom IMAP hosts so replies can be sent from this mailbox.
                        </p>
                      </div>

                      <input
                        type="text"
                        placeholder="SMTP host, e.g. smtp.company.com"
                        value={form.smtpHost || ""}
                        onChange={(e) => setForm((prev) => ({ ...prev, smtpHost: e.target.value }))}
                        className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                      />

                      <div className="grid grid-cols-[1fr_110px] gap-3">
                        <input
                          type="text"
                          placeholder="SMTP username"
                          value={form.smtpUsername || form.email.trim()}
                          onChange={(e) => setForm((prev) => ({ ...prev, smtpUsername: e.target.value }))}
                          className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                        />
                        <input
                          type="number"
                          min={1}
                          placeholder="587"
                          value={form.smtpPort || 587}
                          onChange={(e) =>
                            setForm((prev) => ({
                              ...prev,
                              smtpPort: Number(e.target.value) || 587,
                            }))
                          }
                          className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                        />
                      </div>

                      <input
                        type="password"
                        placeholder="SMTP password or app password"
                        value={form.smtpPassword || ""}
                        onChange={(e) => setForm((prev) => ({ ...prev, smtpPassword: e.target.value }))}
                        className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition"
                      />

                      <div className="flex flex-wrap gap-4 text-xs font-semibold text-white">
                        <label className="flex items-center gap-2">
                          <input
                            type="checkbox"
                            checked={form.smtpStartTlsEnabled ?? true}
                            onChange={(e) =>
                              setForm((prev) => ({
                                ...prev,
                                smtpStartTlsEnabled: e.target.checked,
                              }))
                            }
                          />
                          STARTTLS
                        </label>
                        <label className="flex items-center gap-2">
                          <input
                            type="checkbox"
                            checked={form.smtpSslEnabled ?? false}
                            onChange={(e) =>
                              setForm((prev) => ({
                                ...prev,
                                smtpSslEnabled: e.target.checked,
                              }))
                            }
                          />
                          SSL
                        </label>
                      </div>
                    </div>
                  )}
                </div>
              </div>
            )}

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
              {form.provider === "GMAIL" && "Connect mailbox via Google"}
              {form.provider === "MICROSOFT_GRAPH" && "Connect mailbox via Microsoft"}
              {form.provider === "IMAP" && "Connect mailbox via IMAP"}
              {form.provider === "SMTP" && "SMTP inbound is not supported"}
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
