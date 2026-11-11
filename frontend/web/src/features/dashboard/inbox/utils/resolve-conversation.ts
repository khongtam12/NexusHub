import { conversationService } from "@/services/conversation.service";
import { messageService } from "@/services/message.service";

/**
 * Đóng hội thoại kèm tin hệ thống, dùng chung cho nút Resolve và action "Đóng hội thoại" của macro.
 */
export async function resolveConversation(conversationId: string): Promise<void> {
  await conversationService.updateConversationStatus(conversationId, "RESOLVED");
  await messageService.sendMessage({
    conversation_id: conversationId,
    direction: "INTERNAL",
    sender_type: "SYSTEM",
    sender_id: "system",
    content: "Conversation was closed by an agent",
    message_type: "SYSTEM",
    delivery_status: "SENT",
    is_internal: true,
  });
}
