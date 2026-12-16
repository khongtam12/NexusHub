import { apiClient } from "./api";

export interface CopilotCitation {
  chunk_id: string;
  document_id: string;
}

export interface CopilotMedia {
  asset_id: string;
  url: string;
  content_type: string;
  label?: string | null;
  page_number?: number | null;
}

export type CopilotDraftInsertion = { id: string; text: string };

/** A Copilot ACTION is only a proposal: the client performs it after the staff member confirms. */
export type CopilotProposal =
  | {
      action: "update_ticket";
      ticketId: string;
      number: number | string;
      field: "priority" | "status";
      from: string;
      to: string;
    }
  | { action: "add_internal_note"; text: string }
  | { action: "create_ticket"; title: string; description: string };

export function readCopilotProposal(toolData: Record<string, unknown> | null | undefined): CopilotProposal | null {
  const raw = toolData?.proposal;
  if (!raw || typeof raw !== "object") return null;
  const p = raw as Record<string, unknown>;
  const str = (value: unknown) => typeof value === "string" && value.length > 0;
  if (p.action === "update_ticket" && str(p.ticketId) && (p.field === "priority" || p.field === "status")
      && str(p.from) && str(p.to) && (typeof p.number === "number" || str(p.number))) {
    return p as CopilotProposal;
  }
  if (p.action === "add_internal_note" && str(p.text)) return p as CopilotProposal;
  if (p.action === "create_ticket" && str(p.title)) {
    return { action: "create_ticket", title: p.title as string, description: typeof p.description === "string" ? p.description : "" };
  }
  return null;
}

export interface CopilotSuggestion {
  tool?: string | null;
  confident: boolean;
  suggestion: string | null;
  citations: CopilotCitation[];
  media?: CopilotMedia[];
  tool_data?: Record<string, unknown> | null;
  unavailable_sources?: string[];
  conversation_sources?: { kind: "message" | "ticket" | "crm"; id: string; label: string }[];
}

// Khớp backend/ai-service/app/api/routers/knowledge_ai.py::copilot_suggest_endpoint.
// api-gateway tự gắn X-Tenant-Id & X-User-Id đã xác thực; ai-service tự định tuyến
// và thực thi tập trung mọi READ/ACTION tool ở Backend (1 round-trip duy nhất).
class KnowledgeCopilotService {
  async suggest(
    query: string,
    conversationId?: string,
    assigneeName?: (id: string) => string | undefined,
    options?: { signal?: AbortSignal },
  ): Promise<CopilotSuggestion> {
    const response = await apiClient.post<CopilotSuggestion>("/knowledge/ai/copilot/suggest", {
      query,
      inbox: true,
      conversation_id: conversationId,
    }, { signal: options?.signal });
    const data = response.data;
    const assigneeId = typeof data.tool_data?.assigneeId === "string" ? data.tool_data.assigneeId : null;
    if (assigneeId && data.suggestion && assigneeName) {
      const displayName = assigneeName(assigneeId);
      if (displayName) {
        return { ...data, suggestion: data.suggestion.replace(assigneeId, displayName) };
      }
    }
    return data;
  }
}

export const knowledgeCopilotService = new KnowledgeCopilotService();
