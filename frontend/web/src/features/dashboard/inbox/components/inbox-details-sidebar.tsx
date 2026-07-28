"use client";

import { ConversationDetailItem } from "@/services/conversation.service";

interface InboxDetailsSidebarProps {
  detailsTab: "details" | "copilot";
  onSelectTab: (tab: "details" | "copilot") => void;
  selectedCard: string;
  selectedConversation: ConversationDetailItem | null;
}

export function InboxDetailsSidebar({
  detailsTab,
  onSelectTab,
  selectedCard,
  selectedConversation,
}: InboxDetailsSidebarProps) {
  return (
    <section className="flex flex-col bg-[#0c0d11] p-3.5 overflow-y-auto">
      <div className="flex border-b border-white/5 mb-4 text-xs font-semibold">
        <button
          onClick={() => onSelectTab("details")}
          className={[
            "flex-1 pb-2 border-b-2 text-center transition",
            detailsTab === "details"
              ? "border-sky-500 text-white"
              : "border-transparent text-slate-500 hover:text-white",
          ].join(" ")}
        >
          Details
        </button>
        <button
          onClick={() => onSelectTab("copilot")}
          className={[
            "flex-1 pb-2 border-b-2 text-center transition",
            detailsTab === "copilot"
              ? "border-sky-500 text-white"
              : "border-transparent text-slate-500 hover:text-white",
          ].join(" ")}
        >
          Copilot
        </button>
      </div>

      {detailsTab === "details" ? (
        <div className="space-y-4 text-xs">
          <div className="pb-3 border-b border-white/5">
            <div className="text-[10px] font-bold uppercase tracking-wider text-slate-500">
              Assignee
            </div>
            <div className="mt-2 flex items-center gap-2">
              <div className="h-6 w-6 rounded-full bg-sky-600 flex items-center justify-center text-[10px] font-bold">
                TK
              </div>
              <span className="font-semibold text-slate-200">Tam Khong (Agent)</span>
            </div>
            <div className="mt-1 text-[10px] text-slate-500">Channel: {selectedCard.toUpperCase()}</div>
          </div>

          <div className="pb-3 border-b border-white/5">
            <div className="text-[10px] font-bold uppercase tracking-wider text-slate-500">
              Customer
            </div>
            <div className="mt-2 space-y-1 text-[11px] text-slate-300">
              <div className="font-semibold text-slate-100">
                {selectedConversation?.contactName || "Khach hang"}
              </div>
              {selectedConversation?.contactEmail ? (
                <div className="text-slate-400">{selectedConversation.contactEmail}</div>
              ) : null}
              {selectedConversation?.contactPhone ? (
                <div className="text-slate-400">{selectedConversation.contactPhone}</div>
              ) : null}
              {selectedConversation?.contactCompany ? (
                <div className="text-slate-400">{selectedConversation.contactCompany}</div>
              ) : null}
            </div>
          </div>

          <div className="pb-3 border-b border-white/5">
            <div className="text-[10px] font-bold uppercase tracking-wider text-slate-500 mb-2">
              Delivery status legend
            </div>
            <div className="space-y-1.5 text-[11px] text-slate-400">
              <div className="flex items-center gap-2">
                <span className="text-[9px]">⏳</span> <span>PENDING: Waiting to send</span>
              </div>
              <div className="flex items-center gap-2">
                <span>✓</span> <span>SENT: Sent successfully</span>
              </div>
              <div className="flex items-center gap-2">
                <span className="font-bold">✓✓</span> <span>DELIVERED: Reached device</span>
              </div>
              <div className="flex items-center gap-2">
                <span className="font-bold text-sky-400">✓✓</span> <span>READ: Customer read</span>
              </div>
              <div className="flex items-center gap-2">
                <span>⚠️</span> <span className="text-rose-400">FAILED: Send failed</span>
              </div>
            </div>
          </div>

          <div>
            <div className="flex justify-between items-center text-[10px] font-bold uppercase tracking-wider text-slate-500">
              <span>Conversation attributes</span>
              <span>⏋</span>
            </div>

            <div className="mt-3.5 space-y-3 font-semibold">
              <div>
                <div className="text-[10px] text-slate-500">Selected Channel</div>
                <div className="text-sky-400 capitalize mt-0.5">{selectedCard}</div>
              </div>
              <div>
                <div className="text-[10px] text-slate-500">Backend Endpoint</div>
                <div className="text-slate-300 mt-0.5 font-mono text-[10px]">:8087/api/v1/messages</div>
              </div>
              <div>
                <div className="text-[10px] text-slate-500">Storage DB</div>
                <div className="text-emerald-400 mt-0.5">MongoDB Atlas (message_service_db)</div>
              </div>
            </div>
          </div>
        </div>
      ) : (
        <div className="text-xs space-y-3">
          <div className="rounded-xl bg-gradient-to-r from-sky-500/10 to-indigo-500/10 border border-sky-500/20 p-3 leading-normal">
            <span className="font-bold text-sky-400 block mb-1">AI Copilot Active</span>
            Ask questions about this customer account or request draft suggestions from your knowledge base.
          </div>
          <input
            type="text"
            placeholder="Ask Copilot..."
            className="w-full rounded-lg bg-white/5 border border-white/5 p-2 text-xs placeholder-slate-500 outline-none focus:border-white/10"
          />
        </div>
      )}
    </section>
  );
}
