import { apiClient } from "./api";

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
}

export interface Message {
  id: string;
  conversation_id: string;
  direction: MessageDirection;
  sender_type: SenderType;
  sender_id: string;
  sender_name?: string;
  sender_avatar?: string;
  message_type: MessageType;
  content: string;
  payload?: Record<string, unknown>;
  channel_message_id?: string;
  attachments?: Attachment[];
  delivery_status: DeliveryStatus;
  sent_at: string;
  created_at?: string;
  updated_at?: string;
}

export const INITIAL_MOCK_MESSAGES: Record<string, Message[]> = {
  messenger: [
    {
      id: "msg-101",
      conversation_id: "conv-messenger",
      direction: "INBOUND",
      sender_type: "CUSTOMER",
      sender_id: "cust-001",
      sender_name: "Tám Khổng (Khách hàng)",
      sender_avatar: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=100&auto=format&fit=crop&q=80",
      message_type: "TEXT",
      content: "Xin chào! Cho mình hỏi cách cài đặt Widget Messenger lên website với ạ?",
      delivery_status: "READ",
      sent_at: new Date(Date.now() - 1000 * 60 * 45).toISOString(),
    },
    {
      id: "msg-102",
      conversation_id: "conv-messenger",
      direction: "OUTBOUND",
      sender_type: "BOT",
      sender_id: "bot-001",
      sender_name: "Fin AI Bot",
      sender_avatar: "https://images.unsplash.com/photo-1618005182384-a83a8bd57fbe?w=100&auto=format&fit=crop&q=80",
      message_type: "TEXT",
      content: "Chào bạn! Bạn có thể chèn đoạn mã script Messenger Widget vào thẻ `<head>` của trang web hoặc cài qua Google Tag Manager nhé.",
      delivery_status: "DELIVERED",
      sent_at: new Date(Date.now() - 1000 * 60 * 43).toISOString(),
    },
    {
      id: "msg-103",
      conversation_id: "conv-messenger",
      direction: "INBOUND",
      sender_type: "CUSTOMER",
      sender_id: "cust-001",
      sender_name: "Tám Khổng (Khách hàng)",
      sender_avatar: "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=100&auto=format&fit=crop&q=80",
      message_type: "TEXT",
      content: "Cảm ơn Bot! Nhưng mình gán script rồi mà khung chat chưa hiện lên. Bạn gọi giúp mình nhân viên tư vấn với ạ.",
      delivery_status: "READ",
      sent_at: new Date(Date.now() - 1000 * 60 * 30).toISOString(),
    },
    {
      id: "msg-104",
      conversation_id: "conv-messenger",
      direction: "OUTBOUND",
      sender_type: "AGENT",
      sender_id: "agent-777",
      sender_name: "Văn Tám (Chuyên viên Support)",
      sender_avatar: "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=100&auto=format&fit=crop&q=80",
      message_type: "TEXT",
      content: "Dạ em chào anh/chị Tám Khổng! Em là Văn Tám từ bộ phận Kỹ thuật. Anh/chị kiểm tra xem đã whitelist domain website trong phần Settings > Channels chưa ạ?",
      delivery_status: "READ",
      sent_at: new Date(Date.now() - 1000 * 60 * 15).toISOString(),
    },
    {
      id: "msg-105",
      conversation_id: "conv-messenger",
      direction: "OUTBOUND",
      sender_type: "AGENT",
      sender_id: "agent-777",
      sender_name: "Văn Tám (Chuyên viên Support)",
      sender_avatar: "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=100&auto=format&fit=crop&q=80",
      message_type: "TEXT",
      content: "Em vừa gửi hướng dẫn chi tiết qua file tài liệu đính kèm bên dưới, anh/chị xem thử nhé!",
      attachments: [
        {
          id: "att-1",
          file_name: "huong_dan_setup_messenger.pdf",
          file_size_byte: 1048576,
          mime_type: "application/pdf",
        },
      ],
      delivery_status: "DELIVERED",
      sent_at: new Date(Date.now() - 1000 * 60 * 5).toISOString(),
    },
  ],
  email: [
    {
      id: "msg-201",
      conversation_id: "conv-email",
      direction: "INBOUND",
      sender_type: "CUSTOMER",
      sender_id: "cust-002",
      sender_name: "Khách Hàng Doanh Nghiệp (Email)",
      message_type: "EMAIL",
      content: "Kính gửi bộ phận hỗ trợ,\n\nCho tôi hỏi giá gói Enterprise dành cho 50 Agents của NexusHub là bao nhiêu?",
      delivery_status: "READ",
      sent_at: new Date(Date.now() - 1000 * 60 * 120).toISOString(),
    },
    {
      id: "msg-202",
      conversation_id: "conv-email",
      direction: "OUTBOUND",
      sender_type: "AGENT",
      sender_id: "agent-sales",
      sender_name: "Bộ phận Kinh Doanh",
      message_type: "TEXT",
      content: "Chào Quý khách! Đội ngũ Sales đã gửi bảng báo giá chi tiết qua email của Quý khách rồi ạ.",
      delivery_status: "SENT",
      sent_at: new Date(Date.now() - 1000 * 60 * 60).toISOString(),
    },
  ],
  whatsapp: [
    {
      id: "msg-301",
      conversation_id: "conv-whatsapp",
      direction: "INBOUND",
      sender_type: "CUSTOMER",
      sender_id: "cust-003",
      sender_name: "Khách WhatsApp (+84987654321)",
      message_type: "TEXT",
      content: "Hello! Can I connect my WhatsApp Business API key here?",
      delivery_status: "READ",
      sent_at: new Date(Date.now() - 1000 * 60 * 90).toISOString(),
    },
  ],
  phone: [
    {
      id: "msg-401",
      conversation_id: "conv-phone",
      direction: "INBOUND",
      sender_type: "CUSTOMER",
      sender_id: "cust-004",
      sender_name: "Cuộc gọi thoại (0901234567)",
      message_type: "TEXT",
      content: "Hệ thống ghi âm cuộc gọi hỗ trợ: Khách hàng hỏi về chính sách bảo hành sản phẩm.",
      delivery_status: "READ",
      sent_at: new Date(Date.now() - 1000 * 60 * 200).toISOString(),
    },
  ],
};

export class MessageService {
  private directApiUrl = "http://localhost:8087/api/v1/messages";

  async getMessagesByConversation(conversationId: string): Promise<Message[]> {
    try {
      // Try direct Go backend first or fallback
      const response = await fetch(`${this.directApiUrl}/conversation/${conversationId}`);
      if (response.ok) {
        const json = await response.json();
        if (json.data && Array.isArray(json.data) && json.data.length > 0) {
          return json.data;
        }
      }
    } catch {
      // Ignore network error and fallback to mock
    }

    const key = conversationId.replace("conv-", "");
    return INITIAL_MOCK_MESSAGES[key] || INITIAL_MOCK_MESSAGES["messenger"];
  }

  async sendMessage(payload: Partial<Message>): Promise<Message> {
    const newMessage: Message = {
      id: `msg-${Date.now()}`,
      conversation_id: payload.conversation_id || "conv-messenger",
      direction: payload.direction || "OUTBOUND",
      sender_type: payload.sender_type || "AGENT",
      sender_id: payload.sender_id || "agent-current",
      sender_name: payload.sender_name || "Bạn (Agent)",
      message_type: payload.message_type || "TEXT",
      content: payload.content || "",
      attachments: payload.attachments || [],
      delivery_status: "SENT",
      sent_at: new Date().toISOString(),
    };

    try {
      const response = await fetch(this.directApiUrl, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          conversation_id: newMessage.conversation_id,
          sender_id: newMessage.sender_id,
          sender_type: newMessage.sender_type,
          direction: newMessage.direction,
          message_type: newMessage.message_type,
          content: newMessage.content,
          delivery_status: newMessage.delivery_status,
        }),
      });

      if (response.ok) {
        const json = await response.json();
        if (json.data) {
          return {
            ...newMessage,
            ...json.data,
            sender_name: newMessage.sender_name,
          };
        }
      }
    } catch {
      // Ignore backend error for graceful degradation
    }

    return newMessage;
  }
}

export const messageService = new MessageService();
