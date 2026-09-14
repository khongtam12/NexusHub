import { Message } from "@/services/message.service";

export type EmailReplyTarget = {
    messageId: string;
    providerMessageId?: string;
    from: string;
    to?: string;
    subject?: string;
    inReplyTo?: string;
    references?: string;
    preview?: string;
};

const extractEmailAddress = (value?: string) => {
    if (!value) return "";
    const match = value.match(/<([^>]+)>/);
    return (match ? match[1] : value).trim();
};

const asString = (value: unknown) =>
    typeof value === "string" ? value : "";

export function buildEmailReplyTarget(message: Message): EmailReplyTarget | null {
    if (message.message_type !== "EMAIL") return null;

    const payload = message.payload || {};

    const providerMessageId =
        asString(payload.messageId) ||
        message.channel_message_id ||
        "";

    const from =
        asString(payload.fromAddress) ||
        extractEmailAddress(asString(payload.from)) ||
        extractEmailAddress(message.sender_id) ||
        "";

    if (!from || !providerMessageId) return null;

    const subject = asString(payload.subject);
    const existingReferences = asString(payload.references);
    const inReplyTo = asString(payload.inReplyTo);

    return {
        messageId: message.id,
        providerMessageId,
        from,
        to: asString(payload.to),
        subject,
        inReplyTo: providerMessageId,
        references: buildReferences(existingReferences, inReplyTo, providerMessageId),
        preview: message.content || subject || "(no content)",
    };
}

function buildReferences(
    references: string,
    inReplyTo: string,
    providerMessageId: string
) {
    const parts = [references, inReplyTo, providerMessageId]
        .filter(Boolean)
        .join(" ")
        .split(/\s+/);

    return Array.from(new Set(parts)).join(" ");
}