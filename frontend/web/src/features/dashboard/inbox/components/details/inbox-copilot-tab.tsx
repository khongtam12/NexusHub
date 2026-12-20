"use client";

import { useState, useRef, useEffect, useLayoutEffect, useMemo } from "react";
import ReactMarkdown from "react-markdown";
import {
  RobotOutlined,
  SendOutlined,
  LoadingOutlined,
  CopyOutlined,
  CheckOutlined,
  DeleteOutlined,
  FileTextOutlined,
  QuestionCircleOutlined,
} from "@ant-design/icons";
import {
  knowledgeCopilotService,
  readCopilotProposal,
  type CopilotCitation,
  type CopilotProposal,
  type CopilotSuggestion,
} from "@/services/knowledge-copilot.service";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { AI_USAGE_BILLING_URL, getAiQuotaError } from "@/lib/ai-quota-error";
import { ticketService, type TicketPriority, type TicketStatus } from "@/services/ticket.service";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { CreateTicketModal } from "@/features/dashboard/tickets/components/create-ticket-modal";
import { TICKET_PRIORITY_LABELS, TICKET_STATUS_LABELS } from "@/features/dashboard/tickets/utils/ticket-labels";
import { dispatchTicketUpdated } from "@/features/dashboard/tickets/events";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { useKnowledgeQuotaStatus } from "@/hooks/use-knowledge-quota-status";
import { KnowledgeMediaGallery, type KnowledgeMediaItem } from "@/components/media/knowledge-media-gallery";

interface CopilotMessage {
  id: string;
  showBillingLink?: boolean;
  sender: "agent" | "copilot";
  text: string;
  confident?: boolean;
  staffRead?: boolean;
  citations?: CopilotCitation[];
  media?: KnowledgeMediaItem[];
  tool?: CopilotSuggestion["tool"];
  toolData?: CopilotSuggestion["tool_data"];
  sources?: CopilotSuggestion["conversation_sources"];
  unavailableSources?: string[];
  timestamp: Date;
}

type ProposalState = { status: "running" | "done" | "cancelled" | "error"; message?: string };

// The backend keeps no Copilot history, so each conversation's chat lives in this browser tab's
// session and survives switching sidebar tabs or conversations until the tab is closed.
const MAX_STORED_MESSAGES = 50;
type StoredCopilotChat = { messages: CopilotMessage[]; proposalStates: Record<string, ProposalState> };

function loadCopilotChat(storageKey?: string): StoredCopilotChat {
  const empty: StoredCopilotChat = { messages: [], proposalStates: {} };
  if (!storageKey || typeof window === "undefined") return empty;
  try {
    const raw = window.sessionStorage.getItem(storageKey);
    if (!raw) return empty;
    const parsed = JSON.parse(raw) as { messages?: Array<CopilotMessage & { timestamp: string }>; proposalStates?: Record<string, ProposalState> };
    const proposalStates: Record<string, ProposalState> = {};
    for (const [id, state] of Object.entries(parsed.proposalStates ?? {})) {
      // An action still running when the tab was left may or may not have finished.
      proposalStates[id] = state.status === "running"
        ? { status: "error", message: "This action was interrupted. Check the result before trying again." }
        : state;
    }
    return {
      messages: (parsed.messages ?? []).map((msg) => ({ ...msg, timestamp: new Date(msg.timestamp) })),
      proposalStates,
    };
  } catch {
    return empty;
  }
}

function saveCopilotChat(storageKey: string | undefined, chat: StoredCopilotChat) {
  if (!storageKey || typeof window === "undefined") return;
  try {
    if (chat.messages.length === 0) {
      window.sessionStorage.removeItem(storageKey);
      return;
    }
    const messages = chat.messages.slice(-MAX_STORED_MESSAGES);
    const kept = new Set(messages.map((msg) => msg.id));
    const proposalStates = Object.fromEntries(Object.entries(chat.proposalStates).filter(([id]) => kept.has(id)));
    window.sessionStorage.setItem(storageKey, JSON.stringify({ messages, proposalStates }));
  } catch {
    // Ignore storage quota / browser restrictions: the chat still works in memory.
  }
}

function ticketValueLabel(field: "priority" | "status", value: string): string {
  return field === "priority"
    ? TICKET_PRIORITY_LABELS[value as TicketPriority] ?? value
    : TICKET_STATUS_LABELS[value as TicketStatus] ?? value;
}

function proposalSummary(proposal: CopilotProposal): string {
  switch (proposal.action) {
    case "update_ticket":
      return `Change ${proposal.field} of ticket #${proposal.number}: ${ticketValueLabel(proposal.field, proposal.from)} → ${ticketValueLabel(proposal.field, proposal.to)}`;
    case "add_internal_note":
      return "Add this summary as an internal note";
    case "create_ticket":
      return `Create a ticket: ${proposal.title}`;
  }
}

function ProposalCard({
  proposal,
  state,
  disabledReason,
  onConfirm,
  onCancel,
}: {
  proposal: CopilotProposal;
  state?: ProposalState;
  disabledReason?: string;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  const settled = state?.status === "done" || state?.status === "cancelled";
  const running = state?.status === "running";
  return (
    <div className="mt-2 rounded-lg border border-sky-500/30 bg-sky-500/[0.06] p-2 space-y-1.5">
      <p className="text-[10.5px] font-medium text-sky-200">{proposalSummary(proposal)}</p>
      {state?.message && (
        <p className={`text-[10px] ${state.status === "error" ? "text-rose-300" : state.status === "done" ? "text-emerald-300" : "text-slate-400"}`}>
          {state.message}
        </p>
      )}
      {!settled && (disabledReason ? (
        <p className="text-[10px] text-amber-200">{disabledReason}</p>
      ) : (
        <div className="flex items-center justify-end gap-2">
          <button type="button" onClick={onCancel} disabled={running}
            className="rounded px-2 py-1 text-[10px] text-slate-300 hover:bg-white/10 disabled:opacity-50">
            Cancel
          </button>
          <button type="button" onClick={onConfirm} disabled={running}
            className="inline-flex items-center gap-1 rounded bg-sky-600 px-2 py-1 text-[10px] font-medium text-white hover:bg-sky-500 disabled:opacity-50">
            {running && <LoadingOutlined className="text-[9px]" />}
            {proposal.action === "create_ticket" ? "Open ticket form" : "Confirm"}
          </button>
        </div>
      ))}
    </div>
  );
}

const SOURCE_NAMES: Record<string, string> = { crm: "CRM", ticket: "Phiếu hỗ trợ", knowledge: "Tài liệu công khai" };

function parseKnowledgeMedia(text: string): { cleanText: string; media: KnowledgeMediaItem[] } {
  if (!text) return { cleanText: "", media: [] };

  const media: KnowledgeMediaItem[] = [];
  const foundUrls = new Set<string>();

  // 1. Markdown image syntax: ![alt](url)
  const mdImgRegex = /!\[(.*?)\]\(((?:https?:\/\/|\/api\/)[^\s)]+)\)/gi;
  let match: RegExpExecArray | null;
  let counter = 1;

  while ((match = mdImgRegex.exec(text)) !== null) {
    const label = match[1]?.trim() || `Source image ${counter}`;
    const url = match[2]?.trim();
    if (url && !foundUrls.has(url)) {
      foundUrls.add(url);
      media.push({
        assetId: `copilot-asset-${counter++}`,
        url,
        contentType: "image/png",
        label,
      });
    }
  }

  // 2. Standalone image URL regex
  const bareImgRegex = /(?:^|\s)((?:https?:\/\/|\/api\/)[^\s<)]+?\.(?:png|jpg|jpeg|gif|webp|svg))(?:\s|$)/gi;
  while ((match = bareImgRegex.exec(text)) !== null) {
    const url = match[1]?.trim();
    if (url && !foundUrls.has(url)) {
      foundUrls.add(url);
      media.push({
        assetId: `copilot-asset-${counter++}`,
        url,
        contentType: "image/png",
        label: `Knowledge attachment ${counter}`,
      });
    }
  }

  // Remove markdown image syntax from cleanText so it displays cleanly through KnowledgeMediaGallery
  let cleanText = text.replace(mdImgRegex, "").trim();
  cleanText = cleanText.replace(/\n{3,}/g, "\n\n");

  return { cleanText, media };
}

function CopilotMessageBubble({
  msg,
  timezone,
  copiedId,
  onCopy,
  onInsertDraft,
  onSelectMessage,
  onOpenConversation,
  proposalState,
  proposalDisabledReason,
  onConfirmProposal,
  onCancelProposal,
}: {
  msg: CopilotMessage;
  timezone: string;
  copiedId: string | null;
  onCopy: (text: string, id: string) => void;
  onInsertDraft?: (text: string) => void;
  proposalState?: ProposalState;
  proposalDisabledReason?: (proposal: CopilotProposal) => string | undefined;
  onConfirmProposal?: (msgId: string, proposal: CopilotProposal) => void;
  onCancelProposal?: (msgId: string) => void;
  onSelectMessage?: (id: string) => void;
  onOpenConversation?: (conversationId: string, channelType?: string) => void;
}) {
  const isDraft = msg.tool === "draft_reply";
  const { cleanText, media: parsedMedia } = useMemo(() => (msg.staffRead && !isDraft) ? { cleanText: msg.text, media: [] } : parseKnowledgeMedia(msg.text), [msg.text, msg.staffRead, isDraft]);
  const media = useMemo(() => {
    const combined: KnowledgeMediaItem[] = [];
    const seen = new Set<string>();
    for (const item of [...(msg.media || []), ...parsedMedia]) {
      const key = item.assetId || item.url;
      if (!key || seen.has(key)) continue;
      seen.add(key);
      combined.push(item);
    }
    return combined;
  }, [msg.media, parsedMedia]);
  const ticketLinks = useMemo(() => {
    if (msg.tool !== "list_my_assigned_tickets" || !Array.isArray(msg.toolData?.items)) return [];
    return (msg.toolData.items as Array<Record<string, unknown>>).filter(
      (item): item is { number: number | string; conversationId: string; channelType?: string } =>
        typeof item?.conversationId === "string" && item.conversationId.length > 0 && item?.number !== undefined,
    );
  }, [msg.tool, msg.toolData]);
  const proposal = useMemo(() => readCopilotProposal(msg.toolData), [msg.toolData]);

  return (
    <div className={`flex flex-col ${msg.sender === "agent" ? "items-end" : "items-start"} space-y-1`}>
      <div className="flex items-center gap-1 text-[10px] text-slate-500 px-1">
        {msg.sender === "agent" ? (
          <span>You</span>
        ) : (
          <span className="flex items-center gap-1 text-sky-400 font-medium">
            <RobotOutlined className="text-[9px]" /> Copilot
          </span>
        )}
        <span>·</span>
        <span>{msg.timestamp.toLocaleTimeString([], { timeZone: timezone, hour: "2-digit", minute: "2-digit" })}</span>
      </div>

      <div
        className={`max-w-[95%] rounded-xl p-2.5 text-xs leading-relaxed ${
          msg.sender === "agent"
            ? "bg-sky-600/30 border border-sky-500/30 text-slate-100"
            : msg.confident === false
            ? "bg-white/[0.03] border border-amber-500/20 text-slate-300"
            : "bg-[#181924] border border-white/10 text-slate-200"
        }`}
      >
        {msg.staffRead ? (
          <p className="text-xs whitespace-pre-wrap break-words">{cleanText || msg.text}</p>
        ) : msg.sender === "copilot" ? (
          <div className="text-xs leading-relaxed break-words font-normal">
            <ReactMarkdown
              components={{
                a: ({ href, children }) => (
                  <a
                    href={href}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="text-sky-400 hover:text-sky-300 underline underline-offset-2 break-all"
                  >
                    {children}
                  </a>
                ),
                p: ({ children }) => <p className="mb-1.5 last:mb-0 leading-relaxed">{children}</p>,
                ul: ({ children }) => <ul className="list-disc pl-4 mb-1.5 space-y-0.5">{children}</ul>,
                ol: ({ children }) => <ol className="list-decimal pl-4 mb-1.5 space-y-0.5">{children}</ol>,
                li: ({ children }) => <li className="leading-relaxed">{children}</li>,
                code: ({ children }) => (
                  <code className="px-1 py-0.5 rounded bg-white/[0.08] text-sky-300 font-mono text-[10.5px]">
                    {children}
                  </code>
                ),
                blockquote: ({ children }) => (
                  <blockquote className="border-l-2 border-sky-400/40 pl-2.5 my-1.5 italic text-slate-400">
                    {children}
                  </blockquote>
                ),
              }}
            >
              {cleanText || msg.text}
            </ReactMarkdown>
          </div>
        ) : (
          <p className="whitespace-pre-wrap break-words">{msg.text}</p>
        )}
        {msg.showBillingLink && <a href={AI_USAGE_BILLING_URL} className="mt-1.5 inline-block text-sky-300 underline">
          View AI usage
        </a>}

        {/* Reusing KnowledgeMediaGallery from customer chat */}
        {msg.sender === "copilot" && media.length > 0 && (
          <div className="mt-2.5 pt-2 border-t border-white/[0.08]">
            <KnowledgeMediaGallery
              media={media}
              sentAt={msg.timestamp.toISOString()}
              maxItems={6}
            />
          </div>
        )}

        {/* Citations if available */}
        {msg.citations && msg.citations.length > 0 && (
          <div className="mt-2 pt-2 border-t border-white/[0.06] flex items-center gap-1.5 flex-wrap">
            <span className="text-[9px] text-slate-500 font-medium flex items-center gap-1">
              <FileTextOutlined className="text-[8px]" /> Sources:
            </span>
            {msg.citations.map((cite, i) => (
              <span
                key={i}
                className="inline-flex items-center px-1.5 py-0.5 rounded bg-white/[0.05] border border-white/5 text-[9px] text-slate-400 font-mono"
                title={`Document ID: ${cite.document_id}`}
              >
                Doc #{cite.document_id.slice(0, 6)}
              </span>
            ))}
          </div>
        )}

        {ticketLinks.length > 0 && onOpenConversation && (
          <div className="mt-2 flex flex-wrap gap-1.5 border-t border-white/10 pt-2">
            {ticketLinks.map((item) => (
              <button
                type="button"
                key={`${item.number}:${item.conversationId}`}
                onClick={() => onOpenConversation(item.conversationId, typeof item.channelType === "string" ? item.channelType : undefined)}
                className="inline-flex items-center gap-1 rounded border border-sky-500/30 bg-sky-500/10 px-2 py-1 text-[10px] text-sky-200 hover:bg-sky-500/20 transition cursor-pointer"
              >
                <span>Mở hội thoại #{String(item.number)}</span>
                <span>→</span>
              </button>
            ))}
          </div>
        )}
        {proposal && onConfirmProposal && onCancelProposal && (
          <ProposalCard
            proposal={proposal}
            state={proposalState}
            disabledReason={proposalDisabledReason?.(proposal)}
            onConfirm={() => onConfirmProposal(msg.id, proposal)}
            onCancel={() => onCancelProposal(msg.id)}
          />
        )}
        {msg.sources?.length ? (
          <div className="mt-2 flex flex-wrap gap-1 border-t border-white/10 pt-2 text-[10px] text-slate-400">
            <span>Nguồn:</span>
            {msg.sources.map((source) => source.kind === "message" && onSelectMessage ? (
              <button type="button" key={`${source.kind}:${source.id}`} onClick={() => onSelectMessage(source.id)}
                className="px-1 text-sky-300 underline underline-offset-2">{source.label}</button>
            ) : <span key={`${source.kind}:${source.id}`} className="px-1">{source.label}</span>)}
          </div>
        ) : null}
        {msg.unavailableSources?.length ? (
          <p className="mt-2 text-[10px] leading-relaxed text-amber-200">Không sử dụng được: {msg.unavailableSources.map((source) => SOURCE_NAMES[source] || source).join(", ")}.</p>
        ) : null}
        {msg.sender === "copilot" && (!msg.staffRead || isDraft) && msg.confident !== false && (
          <div className="mt-2 flex flex-wrap items-center justify-end gap-2 border-t border-white/[0.06] pt-1.5">
            {isDraft && onInsertDraft && (
              <button type="button" onClick={() => onInsertDraft(cleanText || msg.text)}
                className="rounded border border-sky-500/30 px-2 py-1 text-[10px] text-sky-200 hover:bg-sky-500/15">
                Chèn vào ô soạn
              </button>
            )}
            <button
              type="button"
              onClick={() => onCopy(cleanText || msg.text, msg.id)}
              className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-white/[0.05] hover:bg-white/10 text-slate-300 hover:text-white text-[10px] transition cursor-pointer"
              title="Copy suggestion"
            >
              {copiedId === msg.id ? (
                <>
                  <CheckOutlined className="text-emerald-400 text-[10px]" />
                  <span className="text-emerald-400">Copied</span>
                </>
              ) : (
                <>
                  <CopyOutlined className="text-[10px]" />
                  <span>Copy draft</span>
                </>
              )}
            </button>
          </div>
        )}
      </div>
    </div>
  );
}

export function InboxCopilotTab({ conversationId, storageKey, assigneeName, onInsertDraft, onAddInternalNote, onSelectMessage, onOpenConversation }: {
  conversationId?: string; assigneeName: (id: string) => string | undefined;
  /** sessionStorage key for this conversation's chat; without it the chat is kept in memory only. */
  storageKey?: string;
  onInsertDraft?: (text: string) => void;
  /** Saves an internal note in the open conversation; rejects when the server does not confirm it. */
  onAddInternalNote?: (text: string) => Promise<void>;
  onSelectMessage?: (id: string) => void;
  onOpenConversation?: (conversationId: string, channelType?: string) => void;
}) {
  const timezone = useWorkspaceTimezone();
  const { isOverQuota: knowledgeOverQuota } = useKnowledgeQuotaStatus();
  const [restored] = useState(() => loadCopilotChat(storageKey));
  const [messages, setMessages] = useState<CopilotMessage[]>(restored.messages);
  const [query, setQuery] = useState("");
  const [isLoading, setIsLoading] = useState(false);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const pendingRef = useRef<AbortController | null>(null);
  const { can } = usePermissions();
  const canEditTickets = can(PERMISSIONS.inbox.replyConversations);
  const [proposalStates, setProposalStates] = useState<Record<string, ProposalState>>(restored.proposalStates);
  const [ticketDraft, setTicketDraft] = useState<{ msgId: string; title: string; description: string } | null>(null);

  useEffect(() => {
    saveCopilotChat(storageKey, { messages, proposalStates });
  }, [storageKey, messages, proposalStates]);

  const setProposalState = (msgId: string, state: ProposalState) =>
    setProposalStates((prev) => ({ ...prev, [msgId]: state }));

  const proposalDisabledReason = (proposal: CopilotProposal): string | undefined => {
    if (!conversationId) return "Open the conversation to use this action.";
    if (proposal.action === "add_internal_note") {
      return onAddInternalNote ? undefined : "Internal notes are not available here.";
    }
    return canEditTickets ? undefined : "You don't have permission to edit tickets.";
  };

  const handleConfirmProposal = async (msgId: string, proposal: CopilotProposal) => {
    if (!conversationId || proposalStates[msgId]?.status === "running" || proposalStates[msgId]?.status === "done") return;
    if (proposal.action === "create_ticket") {
      setTicketDraft({ msgId, title: proposal.title, description: proposal.description });
      return;
    }
    setProposalState(msgId, { status: "running" });
    try {
      if (proposal.action === "update_ticket") {
        // The suggestion may be stale: only apply it to the same ticket in the same state.
        const current = await ticketService.getConversationTicket(conversationId);
        if (!current || current.id !== proposal.ticketId || current[proposal.field] !== proposal.from) {
          setProposalState(msgId, { status: "error", message: "This ticket changed after the suggestion. Ask Copilot again." });
          return;
        }
        const updated = await ticketService.updateTicket(proposal.ticketId, proposal.field === "priority"
          ? { priority: proposal.to as TicketPriority }
          : { status: proposal.to as TicketStatus });
        dispatchTicketUpdated(updated);
        setProposalState(msgId, { status: "done", message: `Ticket #${updated.number} updated.` });
      } else {
        if (!onAddInternalNote) return;
        await onAddInternalNote(proposal.text);
        setProposalState(msgId, { status: "done", message: "Internal note added." });
      }
    } catch (err) {
      setProposalState(msgId, {
        status: "error",
        message: err instanceof ApiError && err.status === 403
          ? "You don't have permission to do this."
          : "Copilot couldn't complete this action. Try again.",
      });
    }
  };

  const handleCancelProposal = (msgId: string) =>
    setProposalState(msgId, { status: "cancelled", message: "Cancelled." });

  useLayoutEffect(() => () => {
    pendingRef.current?.abort();
    pendingRef.current = null;
  }, [conversationId]);

  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
  };

  useEffect(() => {
    scrollToBottom();
  }, [messages, isLoading]);

  const handleSend = async () => {
    const textToSend = query.trim();
    if (!textToSend || pendingRef.current || knowledgeOverQuota) return;
    const request = new AbortController();
    pendingRef.current = request;
    const stillCurrent = () => pendingRef.current === request && !request.signal.aborted;

    const agentMessageId = `agent-${Date.now()}`;
    const newAgentMessage: CopilotMessage = {
      id: agentMessageId,
      sender: "agent",
      text: textToSend,
      timestamp: new Date(),
    };

    setMessages((prev) => [...prev, newAgentMessage]);
    setQuery("");
    setIsLoading(true);

    try {
      const response = await knowledgeCopilotService.suggest(textToSend, conversationId, assigneeName, { signal: request.signal });
      if (!stillCurrent()) return;
      const copilotMessageId = `copilot-${Date.now()}`;

      if (response && response.suggestion) {
        setMessages((prev) => [
          ...prev,
          {
            id: copilotMessageId,
            sender: "copilot",
            text: response.suggestion || "",
            confident: response.confident,
            staffRead: Boolean(response.tool),
            tool: response.tool,
            toolData: response.tool_data,
            sources: response.conversation_sources,
            unavailableSources: response.unavailable_sources,
            citations: response.citations || [],
            media: (response.media || []).map((item) => ({
              assetId: item.asset_id,
              url: item.url,
              contentType: item.content_type,
              label: item.label || undefined,
              pageNumber: item.page_number,
            })),
            timestamp: new Date(),
          },
        ]);
      } else {
        setMessages((prev) => [
          ...prev,
          {
            id: copilotMessageId,
            sender: "copilot",
            text:
              "I searched our internal and public knowledge base, but couldn't find enough verified information to answer this query with high confidence.",
            confident: false,
            citations: [],
            timestamp: new Date(),
          },
        ]);
      }
    } catch (err: unknown) {
      if (!stillCurrent()) return;
      const status = err instanceof ApiError ? err.status : undefined;
      const quotaError = getAiQuotaError(err);
      setMessages((prev) => [
        ...prev,
        {
          id: `copilot-error-${Date.now()}`,
          sender: "copilot",
          showBillingLink: quotaError?.billing && can("settings:billing"),
          text: quotaError?.message ?? (status === 403 || status === 404
            ? "Bạn không có quyền xem hội thoại này hoặc hội thoại không còn khả dụng."
            : "Copilot chưa thể đọc ngữ cảnh lúc này. Hãy thử lại."),
          confident: false,
          citations: [],
          timestamp: new Date(),
        },
      ]);
    } finally {
      if (stillCurrent()) {
        pendingRef.current = null;
        setIsLoading(false);
      }
    }
  };

  const handleCopy = (text: string, id: string) => {
    navigator.clipboard.writeText(text);
    setCopiedId(id);
    toast.success("Draft copied to clipboard");
    setTimeout(() => {
      setCopiedId((curr) => (curr === id ? null : curr));
    }, 2000);
  };

  const handleClearHistory = () => {
    pendingRef.current?.abort();
    pendingRef.current = null;
    setIsLoading(false);
    setMessages([]);
    setProposalStates({});
    setTicketDraft(null);
  };

  return (
    <div className="flex flex-col h-[calc(100vh-140px)] min-h-[420px] p-3 text-xs justify-between">
      {/* Top Banner & Action */}
      <div className="space-y-2 mb-2">
        <div className="rounded-xl bg-gradient-to-br from-sky-500/10 via-indigo-500/5 to-transparent border border-sky-500/20 p-2.5">
          <div className="flex items-center justify-between mb-1">
            <div className="flex items-center gap-1.5 font-bold text-sky-400">
              <span className="flex items-center justify-center w-4 h-4 rounded bg-sky-500/20 border border-sky-500/30">
                <RobotOutlined className="text-[10px]" />
              </span>
              <span>AI Copilot Active</span>
            </div>
            {messages.length > 0 && (
              <button
                type="button"
                onClick={handleClearHistory}
                className="text-slate-400 hover:text-rose-400 transition flex items-center gap-1 text-[10px] cursor-pointer"
                title="Clear Copilot chat"
              >
                <DeleteOutlined className="text-[9px]" />
                <span>Clear</span>
              </button>
            )}
          </div>
          <p className="text-slate-400 text-[10.5px] leading-relaxed">
            Đọc hội thoại đang mở. Bạn xem lại bản nháp và tự quyết định khi nào gửi.
          </p>
        </div>
      </div>

      {/* Messages Stream */}
      <div className="flex-1 overflow-y-auto space-y-3 pr-1 py-1 no-scrollbar">
        {messages.length === 0 ? (
          <div className="py-6 flex flex-col items-center justify-center text-center space-y-3 text-slate-500">
            <div className="w-10 h-10 rounded-full bg-white/[0.04] border border-white/10 flex items-center justify-center text-slate-400">
              <QuestionCircleOutlined className="text-lg" />
            </div>
            <div className="space-y-1 max-w-[220px]">
              <p className="font-medium text-slate-300 text-xs">Bạn muốn Copilot giúp gì?</p>
              <p className="text-[10.5px] text-slate-500">
                Hãy đặt câu hỏi như khi nhờ một đồng nghiệp, ví dụ: “Khách này đang cần gì?”
              </p>
            </div>

          </div>
        ) : (
          messages.map((msg) => (
            <CopilotMessageBubble
              key={msg.id}
              msg={msg}
              timezone={timezone}
              copiedId={copiedId}
              onCopy={handleCopy}
              onInsertDraft={onInsertDraft}
              onSelectMessage={onSelectMessage}
              onOpenConversation={onOpenConversation}
              proposalState={proposalStates[msg.id]}
              proposalDisabledReason={proposalDisabledReason}
              onConfirmProposal={handleConfirmProposal}
              onCancelProposal={handleCancelProposal}
            />
          ))
        )}

        {isLoading && (
          <div className="flex items-center gap-2 p-2.5 rounded-xl bg-[#181924] border border-white/10 text-slate-400 text-xs w-fit">
            <LoadingOutlined className="text-sky-400" />
            <span className="animate-pulse">Copilot đang xử lý yêu cầu…</span>
          </div>
        )}

        <div ref={messagesEndRef} />
      </div>

      {/* Input box */}
      <div className="pt-2 border-t border-white/[0.06]">
        {knowledgeOverQuota && (
          <div className="mb-2 rounded-lg border border-amber-500/30 bg-amber-500/10 px-2.5 py-2 text-[10.5px] leading-4 text-amber-200">
            Copilot is paused while knowledge storage is over your plan limit. Free up space in Knowledge Sources to resume.
          </div>
        )}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            handleSend();
          }}
          className="relative flex items-center"
        >
          <input
            type="text"
            aria-label="Hỏi Copilot"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder={
              knowledgeOverQuota
                ? "Copilot paused — free up knowledge storage..."
                : "Nhập câu hỏi cho Copilot…"
            }
            disabled={isLoading || knowledgeOverQuota}
            className="w-full rounded-lg bg-white/[0.04] border border-white/10 px-3 py-2 pr-9 text-xs text-slate-100 placeholder-slate-500 outline-none focus:border-sky-500/50 transition disabled:opacity-50 disabled:cursor-not-allowed"
          />
          <button
            type="submit"
            disabled={!query.trim() || isLoading || knowledgeOverQuota}
            className="absolute right-1.5 p-1 rounded-md text-slate-400 hover:text-sky-400 transition disabled:opacity-30 disabled:cursor-not-allowed cursor-pointer"
            title="Ask Copilot"
          >
            {isLoading ? <LoadingOutlined className="text-xs" /> : <SendOutlined className="text-xs" />}
          </button>
        </form>
      </div>
      {conversationId && (
        <CreateTicketModal
          open={Boolean(ticketDraft)}
          conversationId={conversationId}
          suggestedTitle={ticketDraft?.title}
          suggestedDescription={ticketDraft?.description}
          onClose={() => setTicketDraft(null)}
          onCreated={(ticket) => {
            if (ticketDraft) setProposalState(ticketDraft.msgId, { status: "done", message: `Ticket #${ticket.number} created.` });
            setTicketDraft(null);
          }}
        />
      )}
    </div>
  );
}

