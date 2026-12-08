"use client";

import { useEffect, useState } from "react";
import {
  CheckCircle2,
  ChevronDown,
  Eye,
  EyeOff,
  Loader2,
  Mail,
  ShieldCheck,
  X,
} from "lucide-react";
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

const getDraftStorageKey = (tenantId: string) =>
  `${EMAIL_DRAFT_STORAGE_PREFIX}:${tenantId}`;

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
      autoForwardEnabled:
        typeof parsed.autoForwardEnabled === "boolean"
          ? parsed.autoForwardEnabled
          : true,
      connectionStatus: parsed.connectionStatus || "DISCONNECTED",
    };
  } catch {
    return createDefaultDraft();
  }
};

const saveDraftToSession = (tenantId: string, draft: EmailChannelDraft) => {
  if (typeof window === "undefined") return;

  try {
    window.sessionStorage.setItem(
      getDraftStorageKey(tenantId),
      JSON.stringify(draft),
    );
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
    summary:
      "Use a shared mailbox or department mailbox, then sign in with OAuth and grant access.",
    items: [
      "Prepare the Gmail mailbox you want the inbox to use.",
      "Make sure the mailbox can be accessed by OAuth, not by the system account.",
      "Use the same mailbox email when replying so the customer sees the right sender.",
    ],
  },
  MICROSOFT_GRAPH: {
    title: "Microsoft 365 connect checklist",
    summary:
      "Connect the exact Microsoft mailbox that belongs to this inbox and grant Graph permissions.",
    items: [
      "Choose the Microsoft 365 mailbox for this team inbox.",
      "Sign in with the mailbox owner or an account that can grant consent.",
      "Confirm the mailbox is the one your agents should send from and reply with.",
    ],
  },
  IMAP: {
    title: "IMAP connect checklist",
    summary:
      "Use IMAP credentials for the department mailbox so this inbox can poll incoming emails.",
    items: [
      "Use the mailbox address that belongs to this department inbox.",
      "Use an app password if the provider requires two-step verification.",
      "Confirm the IMAP folder is correct, usually INBOX.",
    ],
  },
  SMTP: {
    title: "SMTP setup checklist",
    summary:
      "SMTP is for sending email. Use IMAP or Gmail API if you want to pull incoming emails.",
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
    passwordNote:
      "Do not use the normal Google login password for Gmail IMAP. Gmail usually requires an app password.",
  },
  MICROSOFT_365: {
    key: "MICROSOFT_365",
    label: "Microsoft 365",
    host: "outlook.office365.com",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint:
      "Microsoft 365 IMAP usually uses outlook.office365.com, port 993, SSL on.",
    passwordTitle: "Microsoft 365 password guidance",
    passwordSteps: [
      "Ask the Microsoft 365 admin whether IMAP basic authentication is enabled for this mailbox.",
      "If basic auth is allowed, use the mailbox email as username and the app password or admin-provided mailbox password.",
      "If the organization blocks password login, connect this mailbox with Microsoft Graph instead.",
    ],
    passwordNote:
      "For Microsoft 365, Microsoft Graph is the safer long-term option because many tenants disable IMAP password login.",
  },
  ZOHO: {
    key: "ZOHO",
    label: "Zoho",
    host: "imap.zoho.com",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint:
      "Zoho usually uses imap.zoho.com, port 993, SSL on. Some regions use a different Zoho host.",
    passwordTitle: "Zoho app password guidance",
    passwordSteps: [
      "Open the Zoho account security settings for the mailbox.",
      "If two-factor authentication is enabled, create an app-specific password.",
      "Use the full mailbox email as username and paste the app password here.",
    ],
    passwordNote:
      "For Zoho Workplace accounts, the admin can restrict IMAP or app passwords. Ask the mail admin if login fails.",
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
    passwordNote:
      "Yahoo commonly rejects the normal account password for IMAP clients. Use the generated app password.",
  },
  CUSTOM: {
    key: "CUSTOM",
    label: "Custom",
    host: "",
    port: 993,
    folder: "INBOX",
    sslEnabled: true,
    hostHint:
      "For another provider, copy the IMAP host, port, SSL setting, and folder from their mail client setup guide.",
    passwordTitle: "Custom provider password guidance",
    passwordSteps: [
      "Search the provider's help center for IMAP settings and app password.",
      "Ask the company mail admin whether IMAP is enabled for this mailbox.",
      "Use an app password if the provider supports it. Otherwise use the mailbox password only if the provider explicitly allows it.",
    ],
    passwordNote:
      "Each provider handles app passwords differently, so the safest instruction is to follow that provider's IMAP/app-password guide.",
  },
};

const imapProviderOrder: ImapProviderKey[] = ["GMAIL", "CUSTOM"];

const detectImapProvider = (host?: string): ImapProviderKey => {
  const normalizedHost = (host || "").trim().toLowerCase();

  if (!normalizedHost) return "CUSTOM";
  if (
    normalizedHost.includes("gmail.com") ||
    normalizedHost.includes("googlemail.com")
  )
    return "GMAIL";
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
      return {
        host: "smtp.gmail.com",
        port: 587,
        sslEnabled: false,
        startTlsEnabled: true,
      };
    case "MICROSOFT_365":
      return {
        host: "smtp.office365.com",
        port: 587,
        sslEnabled: false,
        startTlsEnabled: true,
      };
    case "ZOHO":
      return {
        host: "smtp.zoho.com",
        port: 587,
        sslEnabled: false,
        startTlsEnabled: true,
      };
    case "YAHOO":
      return {
        host: "smtp.mail.yahoo.com",
        port: 587,
        sslEnabled: false,
        startTlsEnabled: true,
      };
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
  imapUsername: draft.imapUsername?.trim() || draft.email,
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
  const [form, setForm] = useState<EmailChannelDraft>(() =>
    loadDraftFromSession(tenantId),
  );
  const [isPasswordGuideOpen, setIsPasswordGuideOpen] = useState(false);
  const [isAdvancedImapOpen, setIsAdvancedImapOpen] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [localConnectionStatus, setLocalConnectionStatus] = useState<
    "DISCONNECTED" | "CONNECTING" | "CONNECTED"
  >("DISCONNECTED");
  const connectionStatus =
    oauthResult === "success"
      ? "CONNECTED"
      : oauthResult === "error"
        ? "DISCONNECTED"
        : localConnectionStatus === "CONNECTED" ||
            form.connectionStatus === "CONNECTED"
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
        oauthErrorMessage || "Cannot connect to the mailbox. Please try again.",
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
  const canCreateChannel =
    isValidEmail &&
    Boolean(form.targetInboxId.trim()) &&
    connectionStatus === "CONNECTED";
  const previewSenderName = form.displayName.trim() || userName;
  const imapProviderKey = detectImapProvider(form.imapHost);
  const activePresetKey: ImapProviderKey =
    imapProviderKey === "GMAIL" ? "GMAIL" : "CUSTOM";
  const imapProviderPreset = imapProviderPresets[activePresetKey];
  const inferredSmtpSettings = inferSmtpSettings(form.imapHost);

  const applyImapPreset = (preset: ImapProviderPreset) => {
    setLocalConnectionStatus("DISCONNECTED");
    setIsAdvancedImapOpen(false);
    setForm((prev) => ({
      ...prev,
      connectionStatus: "DISCONNECTED",
      imapHost:
        preset.key === "CUSTOM"
          ? detectImapProvider(prev.imapHost) === "GMAIL"
            ? ""
            : prev.imapHost || ""
          : preset.host,
      imapPort: preset.port,
      imapUsername: preset.key === "GMAIL" ? "" : prev.imapUsername,
      imapFolder: prev.imapFolder || preset.folder,
      imapSslEnabled: preset.sslEnabled,
    }));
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

    const finalDisplayName =
      form.displayName.trim() || email.split("@")[0] || "Support";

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
          : "Unable to create the email channel. Please try again.",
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
        if (
          !form.email.trim() ||
          !form.imapHost?.trim() ||
          !form.imapPassword?.trim()
        ) {
          setLocalConnectionStatus("DISCONNECTED");
          toast.error(
            "Please enter the mailbox email, IMAP host, and password.",
          );
          return;
        }

        const smtpHost = inferredSmtpSettings?.host || form.smtpHost?.trim();
        const smtpPort = inferredSmtpSettings?.port || form.smtpPort || 587;
        const smtpUsername = form.smtpUsername?.trim() || form.email.trim();
        const smtpPassword = form.smtpPassword || form.imapPassword;
        const smtpSslEnabled =
          inferredSmtpSettings?.sslEnabled ?? form.smtpSslEnabled ?? false;
        const smtpStartTlsEnabled =
          inferredSmtpSettings?.startTlsEnabled ??
          form.smtpStartTlsEnabled ??
          true;

        if (!smtpHost || !smtpPassword?.trim()) {
          setLocalConnectionStatus("DISCONNECTED");
          toast.error(
            "Please fill Advanced SMTP settings for this custom mail server.",
          );
          return;
        }

        await channelService.connectImapMailbox({
          tenantId,
          mailboxEmail: form.email.trim(),
          displayName: form.displayName || form.email,
          imapHost: form.imapHost.trim(),
          imapPort: form.imapPort || 993,
          imapUsername: form.imapUsername?.trim() || form.email.trim(),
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
        toast.error(
          "This provider doesn't support connecting to inbound mailboxes yet.",
        );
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
            : "Cannot initialize OAuth to connect to the mailbox. Please try again.",
      );
      console.error("[AddEmailModal] handleConnectMailbox failed:", error);
    }
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex justify-end animate-in fade-in duration-200">
      <div className="w-full max-w-[520px] h-full bg-[#14151b] border-l border-slate-800 shadow-2xl flex flex-col text-white animate-in slide-in-from-right duration-300">
        {/* Sticky Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-800 shrink-0">
          <div>
            <h2 className="text-sm font-semibold text-white flex items-center gap-2">
              <Mail className="w-4 h-4 text-slate-400" />
              <span>Add email address</span>
            </h2>
            <p className="text-[11px] text-slate-400 mt-0.5">
              Connect a team mailbox via IMAP/SMTP to receive and reply to
              customer emails.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="text-slate-500 hover:text-slate-200 p-1.5 rounded-lg hover:bg-slate-800 transition cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Scrollable Body */}
        <div className="flex-1 overflow-y-auto px-6 py-5">
          <form
            onSubmit={handleSubmit}
            id="add-email-form"
            className="space-y-5"
          >
            {/* Step 1: Channel Details */}
            <div className="rounded-xl border border-slate-800 bg-[#0d0e14] p-4 space-y-4">
              <div className="flex items-center gap-2">
                <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-slate-800 text-[11px] font-semibold text-slate-300 border border-slate-700">
                  1
                </span>
                <h3 className="text-xs font-semibold text-white">
                  Channel details
                </h3>
              </div>

              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label className="text-xs font-medium text-slate-300">
                    Mailbox email address
                  </label>
                  <span className="text-[10px] font-medium text-orange-400">
                    Required
                  </span>
                </div>
                <input
                  type="email"
                  required
                  placeholder="support@company.com"
                  value={form.email}
                  onChange={(e) => {
                    setLocalConnectionStatus("DISCONNECTED");
                    setForm((prev) => ({
                      ...prev,
                      email: e.target.value,
                      connectionStatus: "DISCONNECTED",
                    }));
                  }}
                  className="w-full bg-[#090a0d] border border-slate-800 rounded-xl px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                />
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div className="space-y-1.5">
                  <div className="flex items-center justify-between">
                    <label className="text-xs font-medium text-slate-300">
                      Display name
                    </label>
                    <span className="text-[10px] text-slate-500">Optional</span>
                  </div>
                  <input
                    type="text"
                    placeholder="e.g. Support Team"
                    value={form.displayName}
                    onChange={(e) =>
                      setForm((prev) => ({
                        ...prev,
                        displayName: e.target.value,
                      }))
                    }
                    className="w-full bg-[#090a0d] border border-slate-800 rounded-xl px-3 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                  />
                </div>

                <div className="space-y-1.5">
                  <div className="flex items-center justify-between">
                    <label className="text-xs font-medium text-slate-300">
                      Team Inbox
                    </label>
                    <span className="text-[10px] font-medium text-orange-400">
                      Required
                    </span>
                  </div>
                  <select
                    value={form.targetInboxId}
                    onChange={(e) =>
                      setForm((prev) => ({
                        ...prev,
                        targetInboxId: e.target.value,
                      }))
                    }
                    className="w-full bg-[#090a0d] border border-slate-800 rounded-xl px-3 py-2.5 text-xs text-white focus:outline-none focus:border-orange-500 transition"
                  >
                    <option value="">Select inbox...</option>
                    {inboxes.map((inbox) => (
                      <option key={inbox.id} value={inbox.id}>
                        {inbox.name}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              {/* Compact Sender Preview */}
              <div className="rounded-lg border border-slate-800/80 bg-[#090a0d] px-3 py-2.5 text-[11px] font-mono space-y-0.5">
                <p className="text-slate-300 truncate">
                  <span className="text-slate-500">From:</span>{" "}
                  {previewSenderName} from {workspaceName}{" "}
                  <span className="text-slate-400">
                    &lt;{form.email.trim() || "support@company.com"}&gt;
                  </span>
                </p>
                <p className="text-slate-500 truncate">
                  <span>To:</span> Customer Name &lt;customer@email.com&gt;
                </p>
              </div>
            </div>

            {/* Step 2: IMAP Connection */}
            <div className="rounded-xl border border-slate-800 bg-[#0d0e14] p-4 space-y-4">
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-slate-800 text-[11px] font-semibold text-slate-300 border border-slate-700">
                    2
                  </span>
                  <h3 className="text-xs font-semibold text-white">
                    IMAP &amp; SMTP connection
                  </h3>
                </div>
                <span
                  className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-medium border ${
                    connectionStatus === "CONNECTED"
                      ? "border-emerald-500/30 text-emerald-400 bg-emerald-500/10"
                      : connectionStatus === "CONNECTING"
                        ? "border-amber-500/30 text-amber-300 bg-amber-500/10"
                        : "border-slate-700 text-slate-400 bg-slate-800"
                  }`}
                >
                  {connectionStatus === "CONNECTED" && (
                    <CheckCircle2 className="w-3 h-3" />
                  )}
                  {connectionStatus === "CONNECTED"
                    ? "Connected"
                    : connectionStatus === "CONNECTING"
                      ? "Connecting..."
                      : "Not connected"}
                </span>
              </div>

              {/* Provider Preset Tabs (Gmail tested + Custom fallback) */}
              <div className="grid grid-cols-2 gap-1 p-1 bg-[#090a0d] rounded-xl border border-slate-800">
                {imapProviderOrder.map((key) => {
                  const preset = imapProviderPresets[key];
                  const isActive = activePresetKey === key;

                  return (
                    <button
                      key={preset.key}
                      type="button"
                      onClick={() => applyImapPreset(preset)}
                      className={`py-1.5 px-3 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${
                        isActive
                          ? "bg-slate-800 text-white shadow-sm"
                          : "text-slate-400 hover:text-slate-200 hover:bg-slate-800/40"
                      }`}
                    >
                      <span>
                        {preset.key === "CUSTOM" ? "Custom IMAP" : preset.label}
                      </span>
                      {preset.key === "GMAIL" && (
                        <span className="text-[9px] px-1.5 py-0.5 rounded bg-orange-500/15 text-orange-300 border border-orange-500/25">
                          Recommended
                        </span>
                      )}
                    </button>
                  );
                })}
              </div>

              {/* App Password (shown first in Gmail mode for 1-field setup) */}
              {activePresetKey === "CUSTOM" && (
                <>
                  {/* Host & Port */}
                  <div className="grid grid-cols-[1fr_96px] gap-3">
                    <div className="space-y-1.5">
                      <label className="text-xs font-medium text-slate-300 block">
                        IMAP host
                      </label>
                      <input
                        type="text"
                        placeholder="imap.company.com"
                        value={form.imapHost || ""}
                        onChange={(e) => {
                          setLocalConnectionStatus("DISCONNECTED");
                          setForm((prev) => ({
                            ...prev,
                            imapHost: e.target.value,
                            connectionStatus: "DISCONNECTED",
                          }));
                        }}
                        className="w-full bg-[#090a0d] border border-slate-800 rounded-xl px-3 py-2 text-xs text-white font-mono placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                      />
                    </div>
                    <div className="space-y-1.5">
                      <label className="text-xs font-medium text-slate-300 block">
                        Port
                      </label>
                      <input
                        type="number"
                        min={1}
                        max={65535}
                        placeholder="993"
                        value={form.imapPort || 993}
                        onChange={(e) =>
                          setForm((prev) => ({
                            ...prev,
                            imapPort: Number(e.target.value) || 993,
                          }))
                        }
                        className="w-full bg-[#090a0d] border border-slate-800 rounded-xl px-3 py-2 text-xs text-white font-mono placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                      />
                    </div>
                  </div>

                  {/* Username (editable for Custom) & Folder */}
                  <div className="grid grid-cols-[1fr_110px] gap-3">
                    <div className="space-y-1.5">
                      <div className="flex items-center justify-between">
                        <label className="text-xs font-medium text-slate-300">
                          IMAP username
                        </label>
                        <span className="text-[10px] text-slate-500">
                          Optional
                        </span>
                      </div>
                      <input
                        type="text"
                        aria-label="IMAP username"
                        placeholder={
                          form.email.trim() || "Defaults to email above"
                        }
                        value={form.imapUsername || ""}
                        onChange={(e) => {
                          setLocalConnectionStatus("DISCONNECTED");
                          setForm((prev) => ({
                            ...prev,
                            imapUsername: e.target.value,
                            connectionStatus: "DISCONNECTED",
                          }));
                        }}
                        className="w-full bg-[#090a0d] border border-slate-800 rounded-xl px-3 py-2 text-xs text-white font-mono placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                      />
                    </div>
                    <div className="space-y-1.5">
                      <label className="text-xs font-medium text-slate-300 block">
                        Folder
                      </label>
                      <input
                        type="text"
                        placeholder="INBOX"
                        value={form.imapFolder || ""}
                        onChange={(e) =>
                          setForm((prev) => ({
                            ...prev,
                            imapFolder: e.target.value,
                          }))
                        }
                        className="w-full bg-[#090a0d] border border-slate-800 rounded-xl px-3 py-2 text-xs text-white font-mono placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                      />
                    </div>
                  </div>
                </>
              )}

              {/* App Password */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between gap-2">
                  <label className="text-xs font-medium text-slate-300">
                    {activePresetKey === "GMAIL"
                      ? "Gmail app password"
                      : "Password or app password"}
                  </label>
                  <button
                    type="button"
                    onClick={() => setIsPasswordGuideOpen((open) => !open)}
                    className="text-[11px] font-medium text-orange-400 hover:text-orange-300 transition cursor-pointer"
                  >
                    {isPasswordGuideOpen ? "Hide guide" : "How to get it?"}
                  </button>
                </div>
                <div className="relative">
                  <input
                    type={showPassword ? "text" : "password"}
                    placeholder={
                      activePresetKey === "GMAIL"
                        ? "16-character Google app password"
                        : "Enter mailbox password"
                    }
                    value={form.imapPassword || ""}
                    onChange={(e) => {
                      setLocalConnectionStatus("DISCONNECTED");
                      setForm((prev) => ({
                        ...prev,
                        imapPassword: e.target.value,
                        connectionStatus: "DISCONNECTED",
                      }));
                    }}
                    className="w-full bg-[#090a0d] border border-slate-800 rounded-xl pl-3.5 pr-9 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={
                      showPassword ? "Hide password" : "Show password"
                    }
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-500 hover:text-slate-300 p-1 cursor-pointer"
                  >
                    {showPassword ? (
                      <EyeOff className="w-3.5 h-3.5" />
                    ) : (
                      <Eye className="w-3.5 h-3.5" />
                    )}
                  </button>
                </div>
                <p className="text-[11px] text-slate-500">
                  {activePresetKey === "GMAIL"
                    ? "Use a 16-character Google App Password (requires 2-Step Verification), not your regular login password."
                    : "Use an app-specific password if your mail provider supports two-factor authentication."}
                </p>

                {isPasswordGuideOpen && (
                  <div className="mt-2 rounded-lg border border-slate-800 bg-[#090a0d] px-3.5 py-3 text-[11px] text-slate-400 leading-relaxed space-y-1.5">
                    <p className="font-semibold text-slate-200">
                      {imapProviderPreset.passwordTitle}
                    </p>
                    {imapProviderPreset.passwordSteps.map((step, index) => (
                      <p key={step}>
                        <span className="text-slate-300 font-medium">
                          {index + 1}.
                        </span>{" "}
                        {step}
                      </p>
                    ))}
                  </div>
                )}
              </div>

              {/* Compact Server Summary + Collapsible Advanced Settings for Gmail */}
              {activePresetKey === "GMAIL" ? (
                <div className="rounded-xl border border-slate-800 bg-[#090a0d] overflow-hidden">
                  <button
                    type="button"
                    onClick={() => setIsAdvancedImapOpen((open) => !open)}
                    className="w-full flex items-center justify-between gap-2 px-3.5 py-2.5 text-left hover:bg-slate-800/30 transition cursor-pointer"
                  >
                    <div className="min-w-0">
                      <p className="text-[11px] font-medium text-slate-300">
                        Server defaults (auto-configured)
                      </p>
                      <p className="text-[11px] font-mono text-slate-500 truncate mt-0.5">
                        {form.imapHost || "imap.gmail.com"}:
                        {form.imapPort || 993} ·{" "}
                        {(form.imapSslEnabled ?? true) ? "SSL" : "No SSL"} ·
                        Folder: {form.imapFolder || "INBOX"} · SMTP: 587
                      </p>
                    </div>
                    <span className="shrink-0 inline-flex items-center gap-1 text-[11px] text-slate-400">
                      <span>Advanced</span>
                      <ChevronDown
                        className={`w-3.5 h-3.5 transition-transform ${isAdvancedImapOpen ? "rotate-180" : ""}`}
                      />
                    </span>
                  </button>

                  {isAdvancedImapOpen && (
                    <div className="px-3.5 pb-3.5 pt-2 border-t border-slate-800/80 space-y-3">
                      <div className="grid grid-cols-[1fr_84px_96px] gap-2.5">
                        <div className="space-y-1">
                          <label className="text-[11px] text-slate-400 block">
                            IMAP host
                          </label>
                          <input
                            type="text"
                            value={form.imapHost || ""}
                            onChange={(e) => {
                              setLocalConnectionStatus("DISCONNECTED");
                              setForm((prev) => ({
                                ...prev,
                                imapHost: e.target.value,
                                connectionStatus: "DISCONNECTED",
                              }));
                            }}
                            className="w-full bg-[#14151b] border border-slate-800 rounded-lg px-2.5 py-1.5 text-xs text-white font-mono focus:outline-none focus:border-orange-500"
                          />
                        </div>
                        <div className="space-y-1">
                          <label className="text-[11px] text-slate-400 block">
                            Port
                          </label>
                          <input
                            type="number"
                            min={1}
                            max={65535}
                            value={form.imapPort || 993}
                            onChange={(e) =>
                              setForm((prev) => ({
                                ...prev,
                                imapPort: Number(e.target.value) || 993,
                              }))
                            }
                            className="w-full bg-[#14151b] border border-slate-800 rounded-lg px-2.5 py-1.5 text-xs text-white font-mono focus:outline-none focus:border-orange-500"
                          />
                        </div>
                        <div className="space-y-1">
                          <label className="text-[11px] text-slate-400 block">
                            Folder
                          </label>
                          <input
                            type="text"
                            placeholder="INBOX"
                            value={form.imapFolder || ""}
                            onChange={(e) =>
                              setForm((prev) => ({
                                ...prev,
                                imapFolder: e.target.value,
                              }))
                            }
                            className="w-full bg-[#14151b] border border-slate-800 rounded-lg px-2.5 py-1.5 text-xs text-white font-mono focus:outline-none focus:border-orange-500"
                          />
                        </div>
                      </div>

                      <div className="flex items-center justify-between">
                        <label className="flex items-center gap-2 text-xs text-slate-300 cursor-pointer">
                          <input
                            type="checkbox"
                            checked={form.imapSslEnabled ?? true}
                            onChange={(e) => {
                              const nextSslEnabled = e.target.checked;
                              setForm((prev) => {
                                const currentPort = prev.imapPort || 993;
                                const shouldUseDefaultPort =
                                  currentPort === 993 || currentPort === 143;
                                return {
                                  ...prev,
                                  imapSslEnabled: nextSslEnabled,
                                  imapPort: shouldUseDefaultPort
                                    ? nextSslEnabled
                                      ? 993
                                      : 143
                                    : currentPort,
                                };
                              });
                            }}
                            className="accent-orange-500"
                          />
                          <span>Use SSL (IMAP)</span>
                        </label>
                        <span className="text-[11px] text-slate-500">
                          Keep INBOX unless syncing a custom label.
                        </span>
                      </div>
                    </div>
                  )}
                </div>
              ) : (
                <div className="flex items-center justify-between pt-1">
                  <label className="flex items-center gap-2.5 text-xs font-medium text-slate-200 cursor-pointer">
                    <button
                      type="button"
                      role="switch"
                      aria-checked={form.imapSslEnabled ?? true}
                      onClick={() =>
                        setForm((prev) => {
                          const nextSslEnabled = !(prev.imapSslEnabled ?? true);
                          const currentPort = prev.imapPort || 993;
                          const shouldUseDefaultPort =
                            currentPort === 993 || currentPort === 143;

                          return {
                            ...prev,
                            imapSslEnabled: nextSslEnabled,
                            imapPort: shouldUseDefaultPort
                              ? nextSslEnabled
                                ? 993
                                : 143
                              : currentPort,
                          };
                        })
                      }
                      className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${
                        (form.imapSslEnabled ?? true)
                          ? "bg-orange-500"
                          : "bg-slate-700"
                      }`}
                    >
                      <span
                        className={`pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow-sm transform transition duration-200 ease-in-out ${
                          (form.imapSslEnabled ?? true)
                            ? "translate-x-4"
                            : "translate-x-0"
                        }`}
                      />
                    </button>
                    <span>Use SSL (IMAP)</span>
                  </label>
                  <span className="text-[11px] text-slate-500">
                    Folder is usually INBOX.
                  </span>
                </div>
              )}

              {!inferredSmtpSettings && (
                <div className="rounded-xl border border-slate-800 bg-[#090a0d] p-3.5 space-y-3">
                  <div>
                    <h4 className="text-xs font-semibold text-white">
                      Outgoing SMTP settings
                    </h4>
                    <p className="text-[11px] text-slate-500 mt-0.5">
                      Required for custom mail servers so agents can send
                      replies.
                    </p>
                  </div>

                  <div className="grid grid-cols-[1fr_96px] gap-2.5">
                    <input
                      type="text"
                      placeholder="smtp.company.com"
                      value={form.smtpHost || ""}
                      onChange={(e) =>
                        setForm((prev) => ({
                          ...prev,
                          smtpHost: e.target.value,
                        }))
                      }
                      className="w-full bg-[#14151b] border border-slate-800 rounded-lg px-3 py-2 text-xs text-white font-mono placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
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
                      className="w-full bg-[#14151b] border border-slate-800 rounded-lg px-3 py-2 text-xs text-white font-mono placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                    />
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    <input
                      type="text"
                      placeholder="SMTP username"
                      value={form.smtpUsername || form.email.trim()}
                      onChange={(e) =>
                        setForm((prev) => ({
                          ...prev,
                          smtpUsername: e.target.value,
                        }))
                      }
                      className="w-full bg-[#14151b] border border-slate-800 rounded-lg px-3 py-2 text-xs text-white font-mono placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                    />
                    <input
                      type="password"
                      placeholder="SMTP password"
                      value={form.smtpPassword || ""}
                      onChange={(e) =>
                        setForm((prev) => ({
                          ...prev,
                          smtpPassword: e.target.value,
                        }))
                      }
                      className="w-full bg-[#14151b] border border-slate-800 rounded-lg px-3 py-2 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-orange-500 transition"
                    />
                  </div>

                  <div className="flex flex-wrap gap-4 text-xs text-slate-300">
                    <label className="flex items-center gap-2 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={form.smtpStartTlsEnabled ?? true}
                        onChange={(e) =>
                          setForm((prev) => ({
                            ...prev,
                            smtpStartTlsEnabled: e.target.checked,
                          }))
                        }
                        className="accent-orange-500"
                      />
                      <span>STARTTLS</span>
                    </label>
                    <label className="flex items-center gap-2 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={form.smtpSslEnabled ?? false}
                        onChange={(e) =>
                          setForm((prev) => ({
                            ...prev,
                            smtpSslEnabled: e.target.checked,
                          }))
                        }
                        className="accent-orange-500"
                      />
                      <span>SSL</span>
                    </label>
                  </div>
                </div>
              )}

              {/* Connect Action Button */}
              <button
                type="button"
                disabled={
                  connectionStatus === "CONNECTING" ||
                  !isValidEmail ||
                  !form.imapPassword?.trim()
                }
                onClick={handleConnectMailbox}
                className={`w-full py-2.5 px-4 rounded-xl text-xs font-semibold flex items-center justify-center gap-2 transition cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed ${
                  connectionStatus === "CONNECTED"
                    ? "bg-emerald-500/15 text-emerald-300 border border-emerald-500/30 hover:bg-emerald-500/20"
                    : "bg-slate-800 hover:bg-slate-700 text-white border border-slate-700"
                }`}
              >
                {connectionStatus === "CONNECTING" ? (
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                ) : (
                  <ShieldCheck className="w-3.5 h-3.5" />
                )}
                <span>
                  {connectionStatus === "CONNECTED"
                    ? "Mailbox verified — Re-test connection"
                    : connectionStatus === "CONNECTING"
                      ? "Verifying IMAP & SMTP connection..."
                      : "Verify & connect mailbox"}
                </span>
              </button>
            </div>

            {/* Auto-forward option */}
            <label className="flex items-center justify-between rounded-xl border border-slate-800 bg-[#0d0e14] px-4 py-3 cursor-pointer">
              <div>
                <p className="text-xs font-medium text-white">
                  Automatically sync incoming emails
                </p>
                <p className="text-[11px] text-slate-500 mt-0.5">
                  Poll this mailbox and route new emails to the selected Team
                  Inbox.
                </p>
              </div>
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
                className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${
                  form.autoForwardEnabled ? "bg-orange-500" : "bg-slate-700"
                }`}
              >
                <span
                  className={`pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow-sm transform transition duration-200 ease-in-out ${
                    form.autoForwardEnabled ? "translate-x-4" : "translate-x-0"
                  }`}
                />
              </button>
            </label>
          </form>
        </div>

        {/* Sticky Footer */}
        <div className="flex items-center justify-between gap-3 px-6 py-4 border-t border-slate-800 bg-[#14151b] shrink-0">
          <p className="text-[11px] text-slate-500">
            {connectionStatus === "CONNECTED"
              ? "Ready to create email channel."
              : "Verify mailbox connection in Step 2 first."}
          </p>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 text-xs font-medium transition cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="submit"
              form="add-email-form"
              disabled={!canCreateChannel || isSubmitting}
              className={`px-4 py-2 rounded-xl text-xs font-semibold flex items-center justify-center gap-1.5 transition ${
                canCreateChannel && !isSubmitting
                  ? "bg-orange-500 hover:bg-orange-600 text-white cursor-pointer"
                  : "bg-slate-800 text-slate-500 cursor-not-allowed"
              }`}
            >
              {isSubmitting && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
              <span>Create email channel</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
