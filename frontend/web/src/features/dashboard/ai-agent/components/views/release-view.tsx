"use client";

import { useState } from "react";
import {
  Rocket,
  Pause,
  Play,
  RotateCcw,
  Globe,
  MessageCircle,
  Send,
  Mail,
  Check,
  Users,
} from "lucide-react";
import type { ReleaseMode } from "../../types";

interface ReleaseViewProps {
  releaseMode: ReleaseMode;
  onChangeReleaseMode: (mode: ReleaseMode) => void;
  onOpenTestLab: () => void;
}

export function ReleaseView({
  releaseMode,
  onChangeReleaseMode,
  onOpenTestLab,
}: ReleaseViewProps) {
  const [channels, setChannels] = useState({
    widget: true,
    facebook: true,
    telegram: false,
    email: false,
  });

  const [audienceScope, setAudienceScope] = useState<string>("all");
  const [isRollbackDone, setIsRollbackDone] = useState(false);

  const toggleChannel = (key: keyof typeof channels) => {
    setChannels((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  const handleRollback = () => {
    setIsRollbackDone(true);
    onChangeReleaseMode("SHADOW");
    setTimeout(() => setIsRollbackDone(false), 2500);
  };

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#1f212e] pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            Publishing & Deployment
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Release Management
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm text-[#B5BBC5]">
            Select runtime operational mode, control channel routing, and manage rollout safeguards.
          </p>
        </div>

        {/* Emergency Pause / Resume Buttons */}
        <div className="flex items-center gap-2.5">
          {releaseMode === "LIVE" ? (
            <button
              onClick={() => onChangeReleaseMode("SHADOW")}
              className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-amber-500/30 bg-amber-500/10 px-3.5 text-xs font-semibold text-amber-400 hover:bg-amber-500/20 transition cursor-pointer"
            >
              <Pause className="h-3.5 w-3.5" />
              <span>Pause to Shadow</span>
            </button>
          ) : (
            <button
              onClick={() => onChangeReleaseMode("LIVE")}
              className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#090a0d] hover:bg-[#EBF1F7] transition cursor-pointer shadow-xs active:scale-98"
            >
              <Play className="h-3.5 w-3.5 fill-current" />
              <span>Deploy Live</span>
            </button>
          )}

          <button
            onClick={handleRollback}
            className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-[#1f212e] bg-[#12131a] px-3.5 text-xs font-medium text-[#F5F6F8] hover:bg-[#181a24] transition cursor-pointer"
            title="Rollback to previous stable release v2.0"
          >
            <RotateCcw className="h-3.5 w-3.5 text-[#8B93A1]" />
            <span>{isRollbackDone ? "Rolled back to v2" : "Rollback to v2.0"}</span>
          </button>
        </div>
      </div>

      {/* Mode Selector Cards: Off / Shadow / Live */}
      <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs">
        <div>
          <h2 className="text-sm font-semibold text-[#F5F6F8]">1. Runtime Mode</h2>
          <p className="mt-1 text-xs text-[#8B93A1]">
            We recommend validating in <strong className="text-[#F5F6F8]">Shadow</strong> mode to evaluate model responses before opening <strong className="text-[#F5F6F8]">Live</strong> traffic.
          </p>
        </div>

        <div className="mt-4 grid gap-3.5 lg:grid-cols-3">
          {[
            {
              id: "OFF",
              title: "Disabled (Off)",
              icon: Pause,
              desc: "Agent is inactive. All incoming conversations bypass AI and queue directly to team inboxes.",
            },
            {
              id: "SHADOW",
              title: "Shadow Mode",
              icon: Rocket,
              desc: "Agent runs silently in the background, computing responses and scoring citations without messaging customers.",
            },
            {
              id: "LIVE",
              title: "Live Production",
              icon: Play,
              desc: "Agent actively converses with customers in realtime across enabled communication channels.",
            },
          ].map((mode) => {
            const selected = releaseMode === mode.id;
            return (
              <button
                key={mode.id}
                onClick={() => onChangeReleaseMode(mode.id as ReleaseMode)}
                className={`flex flex-col justify-between rounded-lg border p-4 text-left transition cursor-pointer ${
                  selected
                    ? "border-[#DCE6F2] bg-[#181a24] text-[#F5F6F8] shadow-xs"
                    : "border-[#1f212e] bg-[#0d0e12] text-[#B5BBC5] hover:border-[#8B93A1] hover:bg-[#181a24]/50"
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className={`text-xs font-semibold ${selected ? "text-[#F5F6F8]" : "text-[#B5BBC5]"}`}>
                      {mode.title}
                    </span>
                    {selected && <Check className="h-4 w-4 text-[#DCE6F2]" />}
                  </div>
                  <p className="mt-2 text-xs leading-relaxed text-[#8B93A1]">{mode.desc}</p>
                </div>

                <div className="mt-4 pt-3 border-t border-[#1f212e]/60 font-mono text-[11px] text-[#8B93A1]">
                  {selected ? "Currently Active" : "Click to select"}
                </div>
              </button>
            );
          })}
        </div>
      </section>

      {/* Grid: Channels & Audience Scope */}
      <div className="grid gap-5 lg:grid-cols-2">
        {/* Connected Channels */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">2. Enabled Communication Channels</h2>
              <p className="text-xs text-[#8B93A1]">Toggle customer frontends connected to AI</p>
            </div>
            <Globe className="h-4 w-4 text-[#8B93A1]" />
          </div>

          <div className="space-y-2">
            {[
              { id: "widget", label: "Website Chat Widget", icon: Globe, active: channels.widget },
              { id: "facebook", label: "Facebook Messenger Page", icon: MessageCircle, active: channels.facebook },
              { id: "telegram", label: "Telegram Support Bot", icon: Send, active: channels.telegram },
              { id: "email", label: "Email Auto-Responder", icon: Mail, active: channels.email },
            ].map((ch) => {
              const Icon = ch.icon;
              return (
                <div
                  key={ch.id}
                  className="flex items-center justify-between rounded-lg border border-[#1f212e] bg-[#0d0e12] p-3 hover:bg-[#181a24]/50 transition"
                >
                  <div className="flex items-center gap-2.5">
                    <Icon className="h-4 w-4 text-[#DCE6F2]" />
                    <span className="text-xs font-semibold text-[#F5F6F8]">{ch.label}</span>
                  </div>
                  <button
                    onClick={() => toggleChannel(ch.id as keyof typeof channels)}
                    className={`rounded-md border px-2.5 py-1 text-[11px] font-mono transition cursor-pointer ${
                      ch.active
                        ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-400 font-semibold"
                        : "border-[#1f212e] bg-[#12131a] text-[#8B93A1] hover:text-[#F5F6F8]"
                    }`}
                  >
                    {ch.active ? "ENABLED" : "OFF"}
                  </button>
                </div>
              );
            })}
          </div>
        </section>

        {/* Audience Scope */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">3. Rollout Scope</h2>
              <p className="text-xs text-[#8B93A1]">Control audience percentage exposing the agent</p>
            </div>
            <Users className="h-4 w-4 text-[#8B93A1]" />
          </div>

          <div className="space-y-2">
            {[
              { id: "all", title: "100% Customer Traffic", desc: "Available for all inbound inquiries" },
              { id: "canary", title: "Canary A/B Testing (20%)", desc: "Randomized traffic percentage split" },
              { id: "internal", title: "Internal & VIP Whitelist", desc: "Restricted to pre-registered team accounts" },
            ].map((sc) => (
              <label
                key={sc.id}
                className={`flex cursor-pointer items-start justify-between rounded-lg border p-3.5 transition ${
                  audienceScope === sc.id
                    ? "border-[#DCE6F2] bg-[#181a24] text-[#F5F6F8] shadow-xs"
                    : "border-[#1f212e] bg-[#0d0e12] text-[#B5BBC5] hover:border-[#8B93A1] hover:bg-[#181a24]/50"
                }`}
              >
                <div className="min-w-0 flex-1 pr-3">
                  <div className={`text-xs font-semibold ${audienceScope === sc.id ? "text-[#F5F6F8]" : "text-[#B5BBC5]"}`}>
                    {sc.title}
                  </div>
                  <div className="mt-1 text-xs text-[#8B93A1]">{sc.desc}</div>
                </div>
                <input
                  type="radio"
                  name="audienceScope"
                  checked={audienceScope === sc.id}
                  onChange={() => setAudienceScope(sc.id)}
                  className="mt-0.5 h-3.5 w-3.5 accent-[#DCE6F2] cursor-pointer"
                />
              </label>
            ))}
          </div>
        </section>
      </div>

      {/* Pre-flight Checklist */}
      <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs">
        <div className="flex items-center justify-between pb-3 border-b border-[#1f212e]">
          <div>
            <h2 className="text-sm font-semibold text-[#F5F6F8]">Pre-flight Release Checklist</h2>
            <p className="text-xs text-[#8B93A1]">Quality criteria verified before production deployment</p>
          </div>
          <button
            onClick={onOpenTestLab}
            className="text-xs text-[#DCE6F2] hover:text-white transition cursor-pointer font-semibold"
          >
            Review test cases →
          </button>
        </div>

        <div className="mt-4 grid gap-3 sm:grid-cols-2">
          {[
            { text: "Primary knowledge connectors synchronized", ok: true },
            { text: "System instructions v3 prompt saved", ok: true },
            { text: "18 of 24 test cases passing benchmark", ok: true },
            { text: "Human agent escalation routing configured", ok: true },
          ].map((ck) => (
            <div
              key={ck.text}
              className="flex items-center gap-2.5 rounded-lg border border-[#1f212e] bg-[#0d0e12] p-3 text-xs"
            >
              <div className="flex h-4 w-4 shrink-0 items-center justify-center rounded-md bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
                <Check className="h-2.5 w-2.5" />
              </div>
              <span className="text-[#F5F6F8] font-medium">{ck.text}</span>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
}
