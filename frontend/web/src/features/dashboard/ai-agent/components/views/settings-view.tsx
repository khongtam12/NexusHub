"use client";

import { useState } from "react";
import {
  Bot,
  Save,
  Check,
  History,
} from "lucide-react";

export function SettingsView() {
  const [agentName, setAgentName] = useState("Nexus Assistant");
  const [avatarIndex, setAvatarIndex] = useState(0);
  const [primaryLang, setPrimaryLang] = useState("en");
  const [maxTurns, setMaxTurns] = useState(3);
  const [temperature, setTemperature] = useState(0.2);
  const [isSaved, setIsSaved] = useState(false);

  const avatars = [
    { id: 0, label: "Indigo Accent", bg: "bg-indigo-600/20 border-indigo-500/40 text-indigo-300" },
    { id: 1, label: "Dark Gray", bg: "bg-white/10 border-white/15 text-white" },
    { id: 2, label: "Slate", bg: "bg-slate-800 border-slate-700 text-slate-300" },
    { id: 3, label: "Clean Minimal", bg: "bg-white/5 border-white/10 text-slate-400" },
  ];

  const auditHistory = [
    {
      action: "Updated system instructions prompt draft v3",
      user: "Workspace Admin",
      time: "Today, 14:20",
    },
    {
      action: "Enabled Shadow evaluation on Website Widget",
      user: "Workspace Admin",
      time: "Yesterday, 09:15",
    },
    {
      action: "Added clarification rule for missing order identifiers",
      user: "Lead Support Specialist",
      time: "Oct 8, 2026, 16:45",
    },
    {
      action: "Synchronized knowledge source 'Return Policy 2026'",
      user: "System Automated Sync",
      time: "Oct 5, 2026, 02:00",
    },
  ];

  const handleSave = () => {
    setIsSaved(true);
    setTimeout(() => setIsSaved(false), 2000);
  };

  return (
    <div className="space-y-6 p-5 sm:p-7 max-w-7xl font-sans text-slate-300">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/8 pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-300">
            System Preferences
          </div>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight text-white">
            General Agent Settings
          </h1>
          <p className="mt-1.5 text-sm text-slate-400">
            Manage customer-facing identity, avatar, language defaults, and audit history.
          </p>
        </div>

        <button
          onClick={handleSave}
          className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-500 px-3.5 py-2 text-xs font-semibold text-white transition hover:bg-indigo-400 cursor-pointer shadow-sm active:scale-95"
        >
          {isSaved ? <Check className="h-3.5 w-3.5" /> : <Save className="h-3.5 w-3.5" />}
          <span>{isSaved ? "Saved" : "Save Changes"}</span>
        </button>
      </div>

      <div className="grid gap-5 xl:grid-cols-[1.25fr_0.75fr]">
        {/* Left Column: Identity & Parameters */}
        <div className="space-y-5">
          {/* Identity */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm space-y-4">
            <div>
              <h2 className="text-sm font-semibold text-white">1. Assistant Identity</h2>
              <p className="text-xs text-slate-500">Public profile displayed to end-users in channels</p>
            </div>

            <div className="grid gap-4 sm:grid-cols-[1fr_auto]">
              <div>
                <label className="text-xs font-medium text-slate-300">Display Name</label>
                <input
                  type="text"
                  value={agentName}
                  onChange={(e) => setAgentName(e.target.value)}
                  className="mt-1.5 w-full rounded-xl border border-white/10 bg-[#0c0d11] px-3.5 py-2 text-xs text-white outline-none focus:border-indigo-500/50"
                  placeholder="e.g. Nexus Assistant"
                />
                <span className="mt-1.5 block text-[11px] text-slate-500">
                  Visible to end-customers in the chat widget header and greeting.
                </span>
              </div>

              <div>
                <label className="text-xs font-medium text-slate-300">Avatar Icon</label>
                <div className="mt-1.5 flex gap-2">
                  {avatars.map((av) => (
                    <button
                      key={av.id}
                      onClick={() => setAvatarIndex(av.id)}
                      className={`flex h-8 w-8 items-center justify-center rounded-xl border ${
                        av.bg
                      } text-xs transition cursor-pointer ${
                        avatarIndex === av.id ? "ring-2 ring-indigo-500 scale-105" : "opacity-60 hover:opacity-100"
                      }`}
                      title={av.label}
                    >
                      <Bot className="h-4 w-4" />
                    </button>
                  ))}
                </div>
              </div>
            </div>
          </section>

          {/* Response Parameters */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm space-y-4">
            <div>
              <h2 className="text-sm font-semibold text-white">2. Response Parameters</h2>
              <p className="text-xs text-slate-500">Configure language runtime and hallucination guards</p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label className="text-xs font-medium text-slate-300">Default Language</label>
                <select
                  value={primaryLang}
                  onChange={(e) => setPrimaryLang(e.target.value)}
                  className="mt-1.5 w-full rounded-xl border border-white/10 bg-[#0c0d11] px-3 py-2 text-xs text-slate-200 outline-none cursor-pointer focus:border-indigo-500/50"
                >
                  <option value="en">English (US)</option>
                  <option value="vi">Vietnamese (Tiếng Việt)</option>
                  <option value="auto">Auto-detect per session</option>
                </select>
              </div>

              <div>
                <div className="flex justify-between text-xs font-medium text-slate-300">
                  <span>Max Turns Before Handoff</span>
                  <span className="font-mono text-indigo-300">{maxTurns} turns</span>
                </div>
                <input
                  type="range"
                  min="1"
                  max="6"
                  value={maxTurns}
                  onChange={(e) => setMaxTurns(Number(e.target.value))}
                  aria-label="Max Turns Before Handoff"
                  className="mt-3 w-full accent-indigo-500 cursor-pointer"
                />
              </div>
            </div>

            <div className="pt-3 border-t border-white/8">
              <div className="flex justify-between text-xs font-medium text-slate-300">
                <span>Model Temperature (Creativity vs Determinism)</span>
                <span className="font-mono text-indigo-300">{temperature} (Strict Grounding)</span>
              </div>
              <input
                type="range"
                min="0.0"
                max="0.7"
                step="0.05"
                value={temperature}
                onChange={(e) => setTemperature(Number(e.target.value))}
                aria-label="Model Temperature"
                className="mt-3 w-full accent-indigo-500 cursor-pointer"
              />
              <div className="mt-1.5 flex justify-between text-[11px] text-slate-500">
                <span>0.0 (Strict citation adherence)</span>
                <span>0.7 (Flexible formulation)</span>
              </div>
            </div>
          </section>
        </div>

        {/* Right Column: Audit Log */}
        <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm space-y-4">
          <div className="flex items-center justify-between border-b border-white/8 pb-3">
            <div className="flex items-center gap-2">
              <History className="h-4 w-4 text-slate-400" />
              <h2 className="text-sm font-semibold text-white">Change Log (Audit Trail)</h2>
            </div>
            <span className="text-[11px] text-slate-500">Recent</span>
          </div>

          <div className="space-y-4">
            {auditHistory.map((item, idx) => (
              <div key={idx} className="relative pl-4 before:absolute before:left-1 before:top-2 before:bottom-0 before:w-px before:bg-white/10 last:before:hidden">
                <span className="absolute left-0 top-2 h-2 w-2 rounded-full bg-indigo-400" />
                <div className="text-xs font-medium text-slate-200">{item.action}</div>
                <div className="mt-1 flex items-center gap-2 text-[11px] text-slate-500">
                  <span>{item.user}</span>
                  <span>·</span>
                  <span>{item.time}</span>
                </div>
              </div>
            ))}
          </div>
        </section>
      </div>
    </div>
  );
}
