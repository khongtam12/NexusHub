import { apiClient } from "@/services/api";

export interface FinAiHandoffSettings {
  tenant_id: string;
  bot_version_id: string;
  configured: boolean;
  max_clarification_attempts: number;
  attach_conversation_summary: boolean;
  customer_message_enabled: boolean;
  customer_message: string;
  updated_by?: string | null;
  updated_at?: string | null;
}

export const finAiHandoffService = {
  async get(): Promise<FinAiHandoffSettings> {
    return (await apiClient.get<FinAiHandoffSettings>("/fin-ai/handoff")).data;
  },

  async update(
    maxClarificationAttempts: number,
    attachConversationSummary: boolean,
    customerMessageEnabled: boolean,
    customerMessage: string,
  ): Promise<FinAiHandoffSettings> {
    return (
      await apiClient.put<FinAiHandoffSettings>("/fin-ai/handoff", {
        max_clarification_attempts: maxClarificationAttempts,
        attach_conversation_summary: attachConversationSummary,
        customer_message_enabled: customerMessageEnabled,
        customer_message: customerMessage.trim(),
      })
    ).data;
  },
};
