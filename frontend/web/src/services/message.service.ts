import { apiClient, type ApiResponse } from "./api";

export type MessageDirection = "INBOUND" | "OUTBOUND" | "INTERNAL";
export type SenderType = "CUSTOMER" | "AGENT" | "BOT" | "SYSTEM";
export type MessageType = "TEXT" | "MEDIA" | "CAROUSEL" | "TEMPLATE" | "EMAIL" | "SYSTEM";
export type DeliveryStatus = "PENDING" | "SENT" | "DELIVERED" | "READ" | "FAILED";

export interface Attachment {
  id: string;
  storage_key?: string;
  file_name: string;
  file_size_byte: number;
  mime_type: string;
  file_url?: string;
  content_id?: string;
  disposition?: string;
  inline?: boolean;
  facebook_type?: string;
  attachment_kind?: "image" | "sticker" | "video" | "audio" | "file" | string;
  upload_status?: "READY" | "FAILED" | string;
  upload_error?: string;
  facebook_payload?: Record<string, unknown>;
}

/** Keys that live only in the private bucket: chat v2 and email v2 (inbound, reply and template files). */
const PRIVATE_KEY = /^(?:chat\/attachments|email\/(?:attachments|outbound|templates))\/v2\//;

export const isPrivateChatAttachment = (attachment: Attachment) =>
  PRIVATE_KEY.test(attachment.storage_key ?? "") || PRIVATE_KEY.test(attachment.id ?? "");

export interface PrivateChatAttachmentLink {
  /** Empty for inbound channel media saved before v2; match those by `index`. */
  id?: string;
  /** Position of the attachment in `message.attachments` (and in a reply's copied attachments). */
  index: number;
  url: string;
  expiresAt: string;
}

/** A URL the attachment can be opened with directly: a legacy public URL or a channel's own URL. */
export const directAttachmentUrl = (attachment: Attachment) => {
  const legacy = attachment as unknown as Record<string, string | undefined>;
  return attachment.file_url || legacy.fileUrl || legacy.url || "";
};

/**
 * True when the file lives only in the private bucket: there is a storage key but no direct URL, so the
 * browser has to ask message-service for a short-lived signed link.
 */
export const needsSignedAttachmentUrl = (attachment: Attachment) =>
  Boolean(attachment.storage_key) && !directAttachmentUrl(attachment);

/** A private image extracted from a cited Knowledge document. */
export interface KnowledgeMediaAttachment {
  assetId: string;
  url: string;
  contentType: string;
  label?: string | null;
  pageNumber?: number | null;
  sourceLocator?: string | null;
  sourceChunkId?: string;
  confidence?: number;
}

export interface Reaction {
  emoji: string;
  user_id: string;
  user_name?: string;
  user_avatar?: string;
  created_at?: string;
}

export interface Reply {
  original_message_id: string;
  sender_id: string;
  sender_name?: string;
  message_type: string;
  content: string;
  attachments?: Attachment[];
}

export const getReactionUserName = (r: Record<string, unknown>): string => {
  const name = r.user_name || r.username || r.UserName;
  return name && typeof name === "string" && name.trim() !== ""
    ? name.trim()
    : "Agent";
};

export const getReactionUserAvatar = (r: Record<string, unknown>): string => {
  const avatar = r.user_avatar || r.useravatar || r.UserAvatar;
  return typeof avatar === "string" ? avatar : "";
};

export interface Message {
  /** Inbox-only state; never serialized to the API. */
  localImageSend?: {
    id: string;
    files: File[];
    phase: "uploading" | "saving" | "upload_failed" | "unconfirmed" | "saved";
  };
  id: string;
  conversation_id: string;
  direction: MessageDirection;
  sender_type: SenderType;
  sender_id: string;
  sender_name?: string;
  sender_avatar?: string;
  message_type: MessageType;
  content: string;
  content_html?: string;
  raw_email_storage_key?: string;
  raw_email_url?: string;
  reply?: Reply;
  payload?: Record<string, unknown>;
  channel_message_id?: string;
  attachments?: Attachment[];
  reactions?: Reaction[];
  delivery_status: DeliveryStatus;
  sent_at: string;
  created_at?: string;
  updated_at?: string;
  is_internal?: boolean;
  mentioned_agent_ids?: string[];
}

export interface MessagePage {
  messages: Message[];
  hasMore: boolean;
  nextCursor?: string;
}

const MIN_VALID_MESSAGE_YEAR = 2000;

export function isValidMessageTimestamp(value?: string): boolean {
  if (!value) return false;
  const parsed = new Date(value);
  return !Number.isNaN(parsed.getTime()) && parsed.getUTCFullYear() >= MIN_VALID_MESSAGE_YEAR;
}

export function resolveMessageTimestamp(sentAt?: string, createdAt?: string): string {
  if (isValidMessageTimestamp(sentAt)) return sentAt!;
  if (isValidMessageTimestamp(createdAt)) return createdAt!;
  return sentAt || createdAt || "";
}

function normalizeMessageTimestamp(message: Message): Message {
  return {
    ...message,
    sent_at: resolveMessageTimestamp(message.sent_at, message.created_at),
  };
}

export class MessageService {
  async getPrivateAttachmentLinks(messageId: string, signal?: AbortSignal): Promise<PrivateChatAttachmentLink[]> {
    const response = await apiClient.get<ApiResponse<PrivateChatAttachmentLink[]>>(
      `/messages/by-id/${encodeURIComponent(messageId)}/attachment-urls`, { signal },
    );
    return response.data.data;
  }

  /** Signed links for several messages; messages the agent cannot see are absent from the result. */
  async getAttachmentLinksBatch(messageIds: string[], signal?: AbortSignal): Promise<Record<string, PrivateChatAttachmentLink[]>> {
    const response = await apiClient.post<ApiResponse<Record<string, PrivateChatAttachmentLink[]>>>(
      "/messages/attachment-urls", { message_ids: messageIds }, { signal },
    );
    return response.data.data ?? {};
  }

  /** Saves a text internal note and throws when the server does not confirm it. */
  async sendInternalNote(payload: {
    conversationId: string;
    senderId: string;
    senderName: string;
    content: string;
  }): Promise<Message> {
    const response = await apiClient.post<ApiResponse<Message>>("/messages", {
      conversation_id: payload.conversationId,
      direction: "INTERNAL",
      is_internal: true,
      mentioned_agent_ids: [],
      sender_type: "AGENT",
      sender_id: payload.senderId,
      message_type: "TEXT",
      content: payload.content,
    });
    if (!response.data.data?.id) throw new Error("Note was not confirmed by the server.");
    return normalizeMessageTimestamp({ ...response.data.data, sender_name: payload.senderName });
  }

  async sendPrivateAttachments(payload: {
    conversationId: string;
    senderId: string;
    senderName: string;
    content: string;
    uploadTokens: string[];
    replyTo?: string;
    /** Internal notes stay in the workspace and are never delivered to the customer. */
    isInternal?: boolean;
    mentionedAgentIds?: string[];
  }): Promise<Message> {
    const response = await apiClient.post<ApiResponse<Message>>("/messages", {
      conversation_id: payload.conversationId,
      direction: payload.isInternal ? "INTERNAL" : "OUTBOUND",
      is_internal: payload.isInternal ?? false,
      mentioned_agent_ids: payload.mentionedAgentIds ?? [],
      sender_type: "AGENT",
      sender_id: payload.senderId,
      message_type: "MEDIA",
      content: payload.content,
      attachment_upload_tokens: payload.uploadTokens,
      reply: payload.replyTo ? { original_message_id: payload.replyTo } : undefined,
    });
    if (!response.data.data?.id) throw new Error("Message was not confirmed by the server.");
    return normalizeMessageTimestamp({ ...response.data.data, sender_name: payload.senderName });
  }

  async getMessagesByConversation(
    conversationId: string,
    limit = 20,
    beforeId?: string
  ): Promise<MessagePage> {
    try {
      let url = `/messages/conversation/${conversationId}?limit=${limit}`;
      if (beforeId) {
        url += `&before_id=${encodeURIComponent(beforeId)}`;
      }

      const response = await apiClient.get(url);
      if (response.status === 200 && response.data) {
        const res = response.data as {
          data?: { data?: Message[]; has_more?: boolean; next_cursor?: string };
        };
        if (res.data && Array.isArray(res.data.data)) {
          return {
            messages: res.data.data.map(normalizeMessageTimestamp),
            hasMore: res.data.has_more ?? false,
            nextCursor: res.data.next_cursor,
          };
        }
      }
    } catch {
      // API call failed or network error
    }

    return { messages: [], hasMore: false };
  }

  async sendMessage(payload: Partial<Message>): Promise<Message> {
    const newMessage: Message = {
      id: `msg-${Date.now()}`,
      conversation_id: payload.conversation_id || "conv-messenger",
      direction: payload.direction || "OUTBOUND",
      sender_type: payload.sender_type || "AGENT",
      sender_id: payload.sender_id || "agent-current",
      sender_name: payload.sender_name || "You (Agent)",
      message_type: payload.message_type || "TEXT",
      content: payload.content || "",
      reply: payload.reply,
      attachments: payload.attachments || [],
      delivery_status: "SENT",
      sent_at: new Date().toISOString(),
      is_internal: payload.is_internal,
      mentioned_agent_ids: payload.mentioned_agent_ids,
    };

    try {
      const response = await apiClient.post("/messages", {
        conversation_id: newMessage.conversation_id,
        sender_id: newMessage.sender_id,
        sender_type: newMessage.sender_type,
        direction: newMessage.direction,
        message_type: newMessage.message_type,
        content: newMessage.content,
        reply: newMessage.reply,
        attachments: newMessage.attachments,
        delivery_status: newMessage.delivery_status,
        is_internal: payload.is_internal,
        mentioned_agent_ids: payload.mentioned_agent_ids,
      });

      if ((response.status === 200 || response.status === 201) && response.data) {
        const resData = response.data as { data?: Message };
        if (resData.data) {
          return normalizeMessageTimestamp({
            ...newMessage,
            ...resData.data,
            reply: resData.data.reply || newMessage.reply,
            sender_name: newMessage.sender_name,
          });
        }
      }
    } catch {
      // Fallback local UI update if network fails
    }

    return newMessage;
  }

  async toggleReaction(
    messageId: string,
    emoji: string,
    userId: string,
    userName?: string,
    userAvatar?: string,
    action: "react" | "unreact" = "react"
  ): Promise<Reaction[] | undefined> {
    try {
      const response = await apiClient.post(`/messages/${messageId}/reactions/set`, {
        emoji,
        user_id: userId,
        user_name: userName,
        user_avatar: userAvatar,
        sender_type: "AGENT",
        source: "agent",
        action,
      });

      if (response.status === 200 && response.data) {
        const resData = response.data as { data?: { reactions?: Reaction[] } };
        if (resData.data?.reactions) {
          return resData.data.reactions;
        }
      }
    } catch (err) {
      console.error("Error toggling reaction:", err);
    }
    return undefined;
  }
}

export const messageService = new MessageService();
