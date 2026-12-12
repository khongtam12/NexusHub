"use client";

import { useState, useRef, useEffect, useMemo } from "react";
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
import { knowledgeCopilotService, type CopilotCitation } from "@/services/knowledge-copilot.service";
import { toast } from "@/components/ui/toast";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { useKnowledgeQuotaStatus } from "@/hooks/use-knowledge-quota-status";
import { KnowledgeMediaGallery, type KnowledgeMediaItem } from "@/components/media/knowledge-media-gallery";

interface CopilotMessage {
  id: string;
  sender: "agent" | "copilot";
  text: string;
  confident?: boolean;
  staffRead?: boolean;
  citations?: CopilotCitation[];
  timestamp: Date;
}

const QUICK_PROMPTS = [
  "What is this ticket's priority and who is assigned?",
  "Which open tickets are assigned to me?",
  "How to handle a customer refund request?",
  "What is our warranty and return policy?",
  "Draft a polite apology for a service delay",
];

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
}: {
  msg: CopilotMessage;
  timezone: string;
  copiedId: string | null;
  onCopy: (text: string, id: string) => void;
}) {
  const { cleanText, media } = useMemo(() => parseKnowledgeMedia(msg.text), [msg.text]);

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
          <p className="text-xs whitespace-pre-wrap break-words">{msg.text}</p>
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

            {/* Reusing KnowledgeMediaGallery from customer chat */}
            {media.length > 0 && (
              <div className="mt-2.5 pt-2 border-t border-white/[0.08]">
                <KnowledgeMediaGallery
                  media={media}
                  sentAt={msg.timestamp.toISOString()}
                  maxItems={6}
                />
              </div>
            )}
          </div>
        ) : (
          <p className="whitespace-pre-wrap break-words">{msg.text}</p>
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

        {/* Copilot Action buttons */}
        {msg.sender === "copilot" && !msg.staffRead && msg.confident !== false && (
          <div className="mt-2 pt-1.5 border-t border-white/[0.06] flex items-center justify-end">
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

export function InboxCopilotTab({ conversationId, assigneeName }: {
  conversationId?: string; assigneeName: (id: string) => string | undefined;
}) {
  const timezone = useWorkspaceTimezone();
  const { isOverQuota: knowledgeOverQuota } = useKnowledgeQuotaStatus();
  const [messages, setMessages] = useState<CopilotMessage[]>([]);
  const [query, setQuery] = useState("");
  const [isLoading, setIsLoading] = useState(false);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const messagesEndRef = useRef<HTMLDivElement>(null);

  const scrollToBottom = () => {
    messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
  };

  useEffect(() => {
    scrollToBottom();
  }, [messages, isLoading]);

  const handleSend = async (questionText?: string) => {
    const textToSend = (questionText || query).trim();
    if (!textToSend || isLoading || knowledgeOverQuota) return;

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
      const response = await knowledgeCopilotService.suggest(textToSend, conversationId, assigneeName);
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
            citations: response.citations || [],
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
    } catch (err: any) {
      console.error("Copilot suggestion failed:", err);
      toast.error("Failed to connect to AI Copilot service");
      setMessages((prev) => [
        ...prev,
        {
          id: `copilot-error-${Date.now()}`,
          sender: "copilot",
          text: "Sorry, I encountered an issue connecting to the knowledge AI engine. Please verify the AI service status and try again.",
          confident: false,
          citations: [],
          timestamp: new Date(),
        },
      ]);
    } finally {
      setIsLoading(false);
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
    setMessages([]);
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
            Connected to workspace Knowledge Base (Public & Internal). Ask questions or request draft reply suggestions.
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
              <p className="font-medium text-slate-300 text-xs">How can Copilot assist you?</p>
              <p className="text-[10.5px] text-slate-500">
                Get answers from verified documentation or generate tailored responses for this customer.
              </p>
            </div>

            {/* Quick Starters */}
            <div className="w-full pt-2 space-y-1.5 text-left">
              <div className="text-[10px] uppercase font-semibold text-slate-500 tracking-wider">Suggested queries</div>
              {QUICK_PROMPTS.map((prompt, idx) => (
                <button
                  key={idx}
                  type="button"
                  disabled={knowledgeOverQuota}
                  onClick={() => handleSend(prompt)}
                  className="w-full text-left p-2 rounded-lg bg-white/[0.03] hover:bg-white/[0.07] border border-white/5 transition text-[11px] text-slate-300 hover:text-white cursor-pointer disabled:opacity-40 disabled:cursor-not-allowed"
                >
                  💡 {prompt}
                </button>
              ))}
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
            />
          ))
        )}

        {isLoading && (
          <div className="flex items-center gap-2 p-2.5 rounded-xl bg-[#181924] border border-white/10 text-slate-400 text-xs w-fit">
            <LoadingOutlined className="text-sky-400" />
            <span className="animate-pulse">Copilot is retrieving verified knowledge...</span>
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
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder={
              knowledgeOverQuota
                ? "Copilot paused — free up knowledge storage..."
                : "Ask Copilot from knowledge base..."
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
    </div>
  );
}

