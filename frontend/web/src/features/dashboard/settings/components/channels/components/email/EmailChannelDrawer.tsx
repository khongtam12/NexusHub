type MailProvider = "GMAIL" | "MICROSOFT_GRAPH" | "SMTP";

type EmailChannelDraft = {
    tenantId: string;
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
    ...(draft.provider === "SMTP"
        ? {
            smtpHost: draft.smtpHost,
            smtpPort: draft.smtpPort,
            smtpUsername: draft.smtpUsername,
            smtpPassword: draft.smtpPassword,
        }
        : {}),
});