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
    { id: 0, label: "NexusHub Light", bg: "bg-[#DCE6F2]/15 border-[#DCE6F2]/40 text-[#DCE6F2]" },
    { id: 1, label: "Dark Surface", bg: "bg-[#181a24] border-[#1f212e] text-[#F5F6F8]" },
    { id: 2, label: "Sidebar Tone", bg: "bg-[#0d0e12] border-[#1f212e] text-[#B5BBC5]" },
    { id: 3, label: "Clean Minimal", bg: "bg-[#090a0d] border-[#1f212e] text-[#8B93A1]" },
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
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#242A35] pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            System Preferences
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            General Agent Settings
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm text-[#B5BBC5]">
            Manage customer-facing identity, avatar, language defaults, and audit history.
          </p>
        </div>

        <button
          onClick={handleSave}
          className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
        >
          {isSaved ? <Check className="h-3.5 w-3.5" /> : <Save className="h-3.5 w-3.5" />}
          <span>{isSaved ? "Saved" : "Save Changes"}</span>
        </button>
      </div>

      <div className="grid gap-5 xl:grid-cols-[1.25fr_0.75fr]">
        {/* Left Column: Identity & Parameters */}
        <div className="space-y-5">
          {/* Identity */}
          <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5 sm:p-6 space-y-4">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">1. Assistant Identity</h2>
              <p className="text-xs text-[#8B93A1]">Public profile displayed to end-users in channels</p>
            </div>

            <div className="grid gap-4 sm:grid-cols-[1fr_auto]">
              <div>
                <label className="text-xs font-semibold text-[#F5F6F8]">Display Name</label>
                <input
                  type="text"
                  value={agentName}
                  onChange={(e) => setAgentName(e.target.value)}
                  className="mt-1.5 h-9 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-[#F5F6F8] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] placeholder:text-[#8B93A1]"
                  placeholder="e.g. Nexus Assistant"
                />
                <span className="mt-1.5 block text-[11px] text-[#8B93A1]">
                  Visible to end-customers in the chat widget header and greeting.
                </span>
              </div>

              <div>
                <label className="text-xs font-semibold text-[#F5F6F8]">Avatar Icon</label>
                <div className="mt-1.5 flex gap-2">
                  {avatars.map((av) => (
                    <button
                      key={av.id}
                      onClick={() => setAvatarIndex(av.id)}
                      className={`flex h-9 w-9 items-center justify-center rounded-lg border text-xs transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
                        avatarIndex === av.id
                          ? "border-[#DCE6F2]/40 bg-[#191E28] ring-1 ring-[#DCE6F2]/30 text-[#F5F6F8]"
                          : "border-[#242A35] bg-[#0B0D12] text-[#8B93A1] hover:border-[#343D4C] hover:bg-[#191E28] hover:text-[#F5F6F8]"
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
          <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5 sm:p-6 space-y-4">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">2. Response Parameters</h2>
              <p className="text-xs text-[#8B93A1]">Configure language runtime and hallucination guards</p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2">
              <div>
                <label className="text-xs font-semibold text-[#F5F6F8]">Default Language</label>
                <select
                  value={primaryLang}
                  onChange={(e) => setPrimaryLang(e.target.value)}
                  className="mt-1.5 h-9 w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-[#F5F6F8] outline-none cursor-pointer transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                >
                  <option value="en">English (US)</option>
                  <option value="vi">Vietnamese (Tiếng Việt)</option>
                  <option value="auto">Auto-detect per session</option>
                </select>
              </div>

              <div>
                <div className="flex justify-between text-xs font-semibold text-[#F5F6F8]">
                  <span>Max Turns Before Handoff</span>
                  <span className="font-mono text-[#DCE6F2]">{maxTurns} turns</span>
                </div>
                <input
                  type="range"
                  min="1"
                  max="6"
                  value={maxTurns}
                  onChange={(e) => setMaxTurns(Number(e.target.value))}
                  aria-label="Max Turns Before Handoff"
                  className="mt-3 w-full accent-[#DCE6F2] cursor-pointer"
                />
              </div>
            </div>

            <div className="pt-3 border-t border-[#242A35]">
              <div className="flex justify-between text-xs font-semibold text-[#F5F6F8]">
                <span>Model Temperature (Creativity vs Determinism)</span>
                <span className="font-mono text-[#DCE6F2]">{temperature} (Strict Grounding)</span>
              </div>
              <input
                type="range"
                min="0.0"
                max="0.7"
                step="0.05"
                value={temperature}
                onChange={(e) => setTemperature(Number(e.target.value))}
                aria-label="Model Temperature"
                className="mt-3 w-full accent-[#DCE6F2] cursor-pointer"
              />
              <div className="mt-1.5 flex justify-between text-[11px] text-[#8B93A1]">
                <span>0.0 (Strict citation adherence)</span>
                <span>0.7 (Flexible formulation)</span>
              </div>
            </div>
          </section>
        </div>

        {/* Right Column: Audit Log (Informational Card) */}
        <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5 sm:p-6 space-y-4">
          <div className="flex items-center justify-between border-b border-[#242A35] pb-3">
            <div className="flex items-center gap-2">
              <History className="h-4 w-4 text-[#8B93A1]" />
              <h2 className="text-sm font-semibold text-[#F5F6F8]">Change Log (Audit Trail)</h2>
            </div>
            <span className="text-[11px] font-mono text-[#8B93A1] rounded-md border border-[#242A35] bg-[#0B0D12] px-2 py-0.5">
              Recent
            </span>
          </div>

          <div className="space-y-4">
            {auditHistory.map((item, idx) => (
              <div
                key={idx}
                className="relative pl-4 before:absolute before:left-1 before:top-2 before:bottom-0 before:w-px before:bg-[#242A35] last:before:hidden"
              >
                <span className="absolute left-0 top-2 h-2 w-2 rounded-full bg-[#DCE6F2]" />
                <div className="text-xs font-semibold text-[#F5F6F8]">{item.action}</div>
                <div className="mt-1 flex items-center gap-2 text-[11px] text-[#8B93A1]">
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
