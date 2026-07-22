"use client";

import { useState } from "react";

type CardChannel = "messenger" | "email" | "whatsapp" | "phone";

export function InboxPageFeature() {
  const [selectedCard, setSelectedCard] = useState<CardChannel>("messenger");
  const [inboxCategory, setInboxCategory] = useState("Your inbox");
  const [surveyValue, setSurveyValue] = useState<number | null>(null);
  const [showSurvey, setShowSurvey] = useState(true);
  const [replyText, setReplyText] = useState("");
  const [detailsTab, setDetailsTab] = useState<"details" | "copilot">("details");

  const cardsData = [
    {
      id: "messenger" as const,
      title: "Messenger · [Demo]",
      subtitle: "Install Messenger",
      time: "12d",
      color: "bg-sky-500",
      icon: "💬",
    },
    {
      id: "email" as const,
      title: "Email · [Demo]",
      subtitle: "This is a demo email. It shows how email...",
      time: "12d",
      color: "bg-indigo-500",
      icon: "✉️",
    },
    {
      id: "whatsapp" as const,
      title: "WhatsApp · [Demo]",
      subtitle: "Set up WhatsApp or social channels",
      time: "12d",
      color: "bg-green-500",
      icon: "📞",
    },
    {
      id: "phone" as const,
      title: "Phone · [Demo]",
      subtitle: "Set up phone or SMS",
      time: "12d",
      color: "bg-rose-500",
      icon: "☎️",
    },
  ];

  return (
    <div className="flex flex-col h-full w-full overflow-hidden bg-[#090a0d] text-white">
      {/* 4-Column Layout */}
      <div className="grid h-full min-h-0 w-full flex-1 grid-cols-1 divide-x divide-white/5 lg:grid-cols-[240px_300px_1fr_280px]">
        
        {/* Column 1: Local Navigation */}
        <section className="flex flex-col bg-[#0c0d11] p-3 overflow-y-auto no-scrollbar">
          <div className="flex items-center justify-between px-2 pb-3 pt-1">
            <div className="text-lg font-bold tracking-tight text-white">Inbox</div>
            <button className="flex h-8 w-8 items-center justify-center rounded-xl bg-white/10 text-lg hover:bg-white/20 transition">
              +
            </button>
          </div>

          {/* Search box */}
          <div className="relative mb-4 px-2">
            <input
              type="text"
              placeholder="Search..."
              className="w-full rounded-xl bg-white/5 border border-white/5 pl-8 pr-3 py-1.5 text-xs placeholder-slate-500 outline-none focus:border-white/10"
            />
            <span className="absolute left-4 top-1/2 -translate-y-1/2 text-slate-500 text-xs">⌕</span>
          </div>

          {/* Categories */}
          <div className="space-y-0.5 mb-6">
            {[
              { name: "Your inbox", count: "4" },
              { name: "Mentions", count: "0" },
              { name: "Created by you", count: "0" },
              { name: "All", count: "4" },
              { name: "Unassigned", count: "0" },
              { name: "Spam", count: "0" },
              { name: "Dashboard", count: "" },
            ].map((cat) => (
              <button
                key={cat.name}
                onClick={() => setInboxCategory(cat.name)}
                className={[
                  "flex w-full items-center justify-between rounded-xl px-3 py-2 text-left text-xs font-semibold transition-colors",
                  inboxCategory === cat.name
                    ? "bg-white/10 text-white"
                    : "text-slate-400 hover:bg-white/5 hover:text-white",
                ].join(" ")}
              >
                <span>{cat.name}</span>
                {cat.count && (
                  <span className="rounded-full bg-white/5 px-1.5 py-0.5 text-[10px] text-slate-400">
                    {cat.count}
                  </span>
                )}
              </button>
            ))}
          </div>

          {/* Groups list accordions */}
          <div className="space-y-4 text-xs font-semibold text-slate-400">
            <div>
              <div className="flex items-center justify-between px-3 pb-1 hover:text-white cursor-pointer group">
                <span className="text-[10px] uppercase tracking-wider">Fin for Service</span>
                <span className="opacity-0 group-hover:opacity-100 transition-opacity">+</span>
              </div>
              <div className="space-y-0.5 pl-3">
                {["All conversations", "Resolved", "Needs teammate input", "Escalated & Handoff", "Pending"].map((sub) => (
                  <button key={sub} className="block w-full py-1 text-left hover:text-white transition">
                    • {sub}
                  </button>
                ))}
              </div>
            </div>

            <div>
              <div className="flex items-center justify-between px-3 pb-1 hover:text-white cursor-pointer group">
                <span className="text-[10px] uppercase tracking-wider">Team inboxes</span>
                <span>+</span>
              </div>
            </div>

            <div>
              <div className="flex items-center justify-between px-3 pb-1 hover:text-white cursor-pointer group">
                <span className="text-[10px] uppercase tracking-wider">Teammates</span>
                <span>+</span>
              </div>
            </div>
          </div>

          {/* Get set up Box */}
          <div className="mt-auto p-2 bg-gradient-to-br from-indigo-950/40 to-slate-900 rounded-2xl border border-white/5">
            <div className="text-[11px] font-semibold text-indigo-400">Get channels set up</div>
            <p className="text-[10px] text-slate-400 mt-1 leading-normal">
              Direct all incoming communications from email, systems, and chat inside here.
            </p>
          </div>
        </section>

        {/* Column 2: Conversational Cards List */}
        <section className="flex flex-col bg-[#11141b] overflow-y-auto no-scrollbar">
          {/* Header */}
          <div className="flex items-center justify-between border-b border-white/5 px-4 py-3">
            <div className="flex items-center gap-2">
              <span className="text-sm font-semibold">Tám Khổng</span>
              <span className="rounded-full bg-white/5 border border-white/5 px-2 py-0.5 text-[10px] text-slate-400">4 Open</span>
            </div>
            <div className="flex gap-2">
              <button className="text-slate-400 hover:text-white text-xs">🔍</button>
              <button className="text-slate-400 hover:text-white text-xs">Last activity ⌄</button>
            </div>
          </div>

          {/* Cards */}
          <div className="flex-1 divide-y divide-white/5">
            {cardsData.map((card) => (
              <button
                key={card.id}
                onClick={() => setSelectedCard(card.id)}
                className={[
                  "w-full text-left p-4 transition-colors flex items-start gap-3.5",
                  selectedCard === card.id
                    ? "bg-white/5 border-l-2 border-sky-500"
                    : "hover:bg-white/2 border-l-2 border-transparent",
                ].join(" ")}
              >
                <div className={["flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-lg font-bold shadow-sm", card.color].join(" ")}>
                  {card.icon}
                </div>
                <div className="flex-1 min-w-0">
                  <div className="flex items-center justify-between gap-1.5">
                    <span className="text-xs font-semibold text-white truncate">{card.title}</span>
                    <span className="text-[10px] text-slate-500 shrink-0">{card.time}</span>
                  </div>
                  <p className="mt-1 text-xs text-slate-400 truncate leading-relaxed">
                    {card.subtitle}
                  </p>
                </div>
              </button>
            ))}
          </div>

          {/* Bottom control audio track bar */}
          <div className="border-t border-white/5 p-3 flex items-center justify-between bg-[#0e1117] text-[10px] text-slate-500 font-semibold">
            <div className="flex items-center gap-3">
              <button className="hover:text-white">⏸</button>
              <button className="hover:text-white">⏮</button>
              {/* Fake Equalizer track bar */}
              <div className="flex gap-0.5 items-end h-3 w-12 pb-0.5">
                <span className="bg-sky-500/60 w-1 h-3 rounded-full animate-pulse" />
                <span className="bg-sky-500/60 w-1 h-2.5 rounded-full" />
                <span className="bg-sky-500/60 w-1 h-1 rounded-full" />
                <span className="bg-sky-500/60 w-1 h-2 rounded-full animate-pulse" />
                <span className="bg-sky-500/60 w-1 h-3.5 rounded-full" />
              </div>
            </div>
            <span>Monitor Active Session</span>
          </div>
        </section>

        {/* Column 3: Active Chat Window Canvas */}
        <section className="flex flex-col bg-[#141822] overflow-y-auto">
          {/* Header */}
          <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26]">
            <div className="flex items-center gap-2">
              <span className="font-semibold text-sm capitalize">{selectedCard} Channel</span>
              <span className="h-2 w-2 rounded-full bg-emerald-500" />
            </div>
            
            {/* Control buttons */}
            <div className="flex items-center gap-2">
              <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">📊</button>
              <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">⋮</button>
              <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">🌓</button>
              
              <button
                onClick={() => alert("Closing current session")} 
                className="ml-2 rounded-lg bg-white px-3.5 py-1 text-xs font-bold text-slate-900 shadow-sm transition hover:bg-slate-200"
              >
                Close
              </button>
            </div>
          </div>

          {/* Main Card Canvas Content */}
          <div className="flex-1 p-6 space-y-6">
            
            {selectedCard === "messenger" && (
              <div className="rounded-3xl border border-white/5 bg-[#1a1e2a] p-6 shadow-xl">
                {/* SVG connection flow */}
                <div className="flex justify-center items-center gap-6 py-6 mb-4">
                  <div className="flex h-12 w-12 items-center justify-center rounded-full bg-[#1e2333]/90 border border-white/10 text-xl">
                    💬
                  </div>
                  <div className="flex-1 h-px border-t border-dashed border-white/15 max-w-[80px]" />
                  <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-gradient-to-r from-sky-500 to-indigo-600 text-2xl shadow-lg">
                    📬
                  </div>
                  <div className="flex-1 h-px border-t border-dashed border-white/15 max-w-[80px]" />
                  <div className="flex h-12 w-12 items-center justify-center rounded-full bg-[#1e2333]/90 border border-white/10 text-xl">
                    ⚙️
                  </div>
                </div>

                <div className="rounded-2xl bg-[#0f121b] p-5 text-xs leading-relaxed text-slate-300">
                  <span className="font-semibold text-white">This is a demo message.</span> It shows how a customer conversation from the Messenger will look in your Inbox. Conversations handled by Fin AI Agent will also appear here. 
                  <p className="mt-3 text-slate-400">
                    Once a channel is installed, all conversations come straight to your Inbox, so you can route them to the right team.
                  </p>
                </div>

                <div className="mt-5 flex items-center justify-between">
                  <button
                    onClick={() => alert("Install Messenger Routine")} 
                    className="rounded-xl bg-[#2ea2f8] px-4 py-2.5 text-xs font-bold text-white shadow-sm transition hover:bg-sky-400"
                  >
                    Install Messenger
                  </button>
                  <span className="text-[10px] text-slate-500 font-semibold">12d • Demo Environment</span>
                </div>
              </div>
            )}

            {selectedCard === "email" && (
              <div className="rounded-3xl border border-white/5 bg-[#1a1e2a] p-6 shadow-xl">
                <div className="flex justify-center items-center gap-4 py-4 mb-4">
                  <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-indigo-500 text-2xl">
                    ✉️
                  </div>
                </div>
                <h3 className="text-center font-bold text-sm text-white mb-2">Connect Customer Email</h3>
                <div className="rounded-2xl bg-[#0f121b] p-5 text-xs leading-relaxed text-slate-300">
                  Easify support workflows in your team by routing customer emails into Intercom. Configure your support addresses (e.g. support@company.com) to forward directly to your Helpdesk inbox.
                </div>
                <div className="mt-5 flex justify-center">
                  <button
                    onClick={() => alert("Setting up email forwarding...")}
                    className="rounded-xl bg-indigo-600 px-5 py-2.5 text-xs font-bold text-white hover:bg-indigo-500 transition"
                  >
                    Configure Email Forwarding
                  </button>
                </div>
              </div>
            )}

            {selectedCard === "whatsapp" && (
              <div className="rounded-3xl border border-white/5 bg-[#1a1e2a] p-6 shadow-xl">
                <div className="flex justify-center items-center gap-4 py-4 mb-4">
                  <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-green-500 text-2xl">
                    📞
                  </div>
                </div>
                <h3 className="text-center font-bold text-sm text-white mb-2">Connect WhatsApp Business</h3>
                <div className="rounded-2xl bg-[#0f121b] p-5 text-xs leading-relaxed text-slate-300">
                  Engage customers on their preferred chat app by connecting WhatsApp to Intercom. Instantly reply, automate answers with Fin, and share workloads across your team agents.
                </div>
                <div className="mt-5 flex justify-center">
                  <button
                    onClick={() => alert("Connecting WhatsApp...")}
                    className="rounded-xl bg-green-600 px-5 py-2.5 text-xs font-bold text-white hover:bg-green-500 transition"
                  >
                    Connect WhatsApp Channel
                  </button>
                </div>
              </div>
            )}

            {selectedCard === "phone" && (
              <div className="rounded-3xl border border-white/5 bg-[#1a1e2a] p-6 shadow-xl">
                <div className="flex justify-center items-center gap-4 py-4 mb-4">
                  <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-rose-500 text-2xl">
                    ☎️
                  </div>
                </div>
                <h3 className="text-center font-bold text-sm text-white mb-2">Verify Phone / SMS Channel</h3>
                <div className="rounded-2xl bg-[#0f121b] p-5 text-xs leading-relaxed text-slate-300">
                  Integrate voice support and SMS messaging directly in your support queue. Connect standard numbers or purchase virtual SMS support tokens to operate outbound marketing campaigns.
                </div>
                <div className="mt-5 flex justify-center">
                  <button
                    onClick={() => alert("Configuring phone carrier...")}
                    className="rounded-xl bg-rose-600 px-5 py-2.5 text-xs font-bold text-white hover:bg-rose-500 transition"
                  >
                    Verify Phone Number
                  </button>
                </div>
              </div>
            )}

            {/* Survey feedback component */}
            {showSurvey && (
              <div className="rounded-2xl border border-amber-500/10 bg-amber-500/5 p-4 flex items-center justify-between text-xs gap-3">
                <div className="flex-1">
                  <span className="font-semibold text-amber-300">👋 Help us shape our Help Desk product</span>
                  <div className="mt-2 flex gap-1">
                    {[1, 2, 3, 4, 5].map((val) => (
                      <button
                        key={val}
                        onClick={() => {
                          setSurveyValue(val);
                          alert(`Thank you for rating ${val}!`);
                          setShowSurvey(false);
                        }}
                        className={[
                          "h-7 w-7 rounded-lg border text-xs font-bold transition",
                          surveyValue === val
                            ? "border-amber-400 bg-amber-400/20 text-amber-400"
                            : "border-white/10 bg-white/5 text-slate-400 hover:bg-white/10 hover:text-white"
                        ].join(" ")}
                      >
                        {val}
                      </button>
                    ))}
                  </div>
                  <div className="mt-1 flex justify-between text-[9px] text-slate-500 px-0.5">
                    <span>1 - Strongly Disagree</span>
                    <span>5 - Strongly Agree</span>
                  </div>
                </div>
                <button
                  onClick={() => setShowSurvey(false)} 
                  className="text-slate-500 hover:text-white text-base self-start"
                >
                  ✕
                </button>
              </div>
            )}
          </div>

          {/* Reply input control footer */}
          <div className="border-t border-white/5 p-4 bg-[#11141c]">
            <div className="flex items-center justify-between pb-2 text-[11px] text-slate-400">
              <div className="flex items-center gap-2 font-semibold">
                <span className="text-sky-400">⚡ Reply</span>
                <span>Use CtrlK for shortcuts</span>
              </div>
            </div>
            
            <textarea
              value={replyText}
              onChange={(e) => setReplyText(e.target.value)}
              placeholder="Use Ctrl/K for shortcuts"
              className="w-full min-h-[5.5rem] rounded-xl bg-[#0b0e14] border border-white/5 p-3 text-xs placeholder-slate-600 outline-none focus:border-white/10 resize-none text-white"
            />
            
            <div className="flex justify-between items-center mt-2.5">
              <div className="flex gap-2.5 text-slate-500 text-xs">
                <button className="hover:text-white">📎</button>
                <button className="hover:text-white">🙂</button>
                <button className="hover:text-white">💡</button>
              </div>
              <button
                onClick={() => {
                  if (!replyText) return;
                  alert(`Message sent: ${replyText}`);
                  setReplyText("");
                }}
                className={[
                  "rounded-full px-4 py-1.5 text-xs font-semibold shadow-sm transition",
                  replyText 
                    ? "bg-[#2ea2f8] text-white hover:bg-sky-400" 
                    : "bg-white/5 text-slate-500 cursor-not-allowed"
                ].join(" ")}
              >
                Send
              </button>
            </div>
          </div>
        </section>

        {/* Column 4: Right Sidebar Details panel */}
        <section className="flex flex-col bg-[#0c0d11] p-3.5 overflow-y-auto">
          {/* Tabs */}
          <div className="flex border-b border-white/5 mb-4 text-xs font-semibold">
            <button
              onClick={() => setDetailsTab("details")}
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
              onClick={() => setDetailsTab("copilot")}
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
              {/* Assignee */}
              <div className="pb-3 border-b border-white/5">
                <div className="text-[10px] font-bold uppercase tracking-wider text-slate-500">Assignee</div>
                <div className="mt-2 flex items-center gap-2">
                  <div className="h-6 w-6 rounded-full bg-slate-700 flex items-center justify-center text-[10px] font-bold">
                    TK
                  </div>
                  <span className="font-semibold text-slate-350">Tám Khổng</span>
                </div>
                <div className="mt-1 text-[10px] text-slate-500">Team Inbox: Unassigned</div>
              </div>

              {/* Links List */}
              <div className="pb-3 border-b border-white/5">
                <div className="flex justify-between items-center text-[10px] font-bold uppercase tracking-wider text-slate-500">
                  <span>Links</span>
                  <span>⌄</span>
                </div>
                <div className="mt-2.5 space-y-2 text-slate-400 font-semibold">
                  <div className="flex justify-between">
                    <span>Tracker ticket</span>
                    <button className="text-slate-500 hover:text-white">+</button>
                  </div>
                  <div className="flex justify-between">
                    <span>Back-office tickets</span>
                    <button className="text-slate-500 hover:text-white">+</button>
                  </div>
                  <div className="flex justify-between">
                    <span>Side conversations</span>
                    <button className="text-slate-500 hover:text-white">+</button>
                  </div>
                </div>
              </div>

              {/* Conversation Attributes Accordion */}
              <div>
                <div className="flex justify-between items-center text-[10px] font-bold uppercase tracking-wider text-slate-500">
                  <span>Conversation attributes</span>
                  <span>⌄</span>
                </div>
                
                <div className="mt-3.5 space-y-3 font-semibold">
                  <div>
                    <div className="text-[10px] text-slate-500">AI Title</div>
                    <div className="text-slate-300 mt-0.5">Messenger Installation</div>
                  </div>
                  <div>
                    <div className="text-[10px] text-slate-500">ID</div>
                    <div className="text-slate-300 mt-0.5">215474950967745</div>
                  </div>
                  <div>
                    <div className="text-[10px] text-slate-500">Company</div>
                    <div className="text-sky-400 mt-0.5 hover:underline cursor-pointer">[Demo]</div>
                  </div>
                  <div>
                    <div className="text-[10px] text-slate-500">Brand</div>
                    <div className="text-slate-300 mt-0.5">Van Tam</div>
                  </div>
                  <div>
                    <div className="text-[10px] text-slate-500">Subject</div>
                    <button className="text-sky-500 font-bold text-[11px] block mt-0.5 hover:text-sky-400">
                      + Add
                    </button>
                  </div>
                </div>
              </div>
            </div>
          ) : (
            <div className="text-xs space-y-3">
              <div className="rounded-xl bg-gradient-to-r from-sky-500/10 to-indigo-500/10 border border-sky-500/20 p-3 leading-normal">
                <span className="font-bold text-sky-400 block mb-1">🤖 AI Copilot Active</span>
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

      </div>
    </div>
  );
}
