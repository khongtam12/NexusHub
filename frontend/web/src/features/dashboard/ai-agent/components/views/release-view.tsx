"use client";

import {
  Rocket,
  Pause,
  Play,
  Globe,
  MessageCircle,
  Send,
  Mail,
  Check,
  ShieldAlert,
  Loader2,
} from "lucide-react";
import type { ReleaseMode } from "../../types";
import type { FinAiChannel } from "@/services/fin-ai-deployment.service";

interface ReleaseViewProps {
  releaseMode: ReleaseMode;
  channelModes: Partial<Record<FinAiChannel, ReleaseMode>>;
  globalEnabled: boolean;
  loading: boolean;
  saving: boolean;
  onChangeReleaseMode: (mode: ReleaseMode) => void;
  onChangeChannelMode: (channel: FinAiChannel, mode: ReleaseMode) => void;
  onOpenTestLab: () => void;
}

export function ReleaseView({
  releaseMode,
  channelModes,
  globalEnabled,
  loading,
  saving,
  onChangeReleaseMode,
  onChangeChannelMode,
  onOpenTestLab,
}: ReleaseViewProps) {
  const disabled = loading || saving || !globalEnabled;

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

        <div className="flex items-center gap-2.5">
          <button
            onClick={() => onChangeReleaseMode("OFF")}
            disabled={disabled || releaseMode === "OFF"}
            className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3.5 text-xs font-semibold text-rose-300 transition enabled:hover:bg-rose-500/20 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {saving ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Pause className="h-3.5 w-3.5" />}
            <span>Emergency stop</span>
          </button>
        </div>
      </div>

      {!globalEnabled && (
        <div className="flex items-start gap-3 rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-xs text-rose-200">
          <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0" />
          <div><strong>Global kill switch is active.</strong> Tenant settings are retained, but no AI turn can run until the service-level switch is restored.</div>
        </div>
      )}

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
                disabled={disabled}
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

      {/* Grid: Channels & runtime guarantees */}
      <div className="grid gap-5 lg:grid-cols-2">
        {/* Connected Channels */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">2. Enabled Communication Channels</h2>
              <p className="text-xs text-[#8B93A1]">Override the tenant mode for each customer entry point</p>
            </div>
            <Globe className="h-4 w-4 text-[#8B93A1]" />
          </div>

          <div className="space-y-2">
            {[
              { id: "WEB_WIDGET" as const, label: "Website Chat Widget", icon: Globe },
              { id: "FB_MESSENGER" as const, label: "Facebook Messenger Page", icon: MessageCircle },
              { id: "TELEGRAM" as const, label: "Telegram Support Bot", icon: Send },
              { id: "EMAIL" as const, label: "Email Auto-Responder", icon: Mail },
            ].map((ch) => {
              const Icon = ch.icon;
              const effectiveMode = channelModes[ch.id] ?? releaseMode;
              return (
                <div
                  key={ch.id}
                  className="flex items-center justify-between rounded-lg border border-[#1f212e] bg-[#0d0e12] p-3 hover:bg-[#181a24]/50 transition"
                >
                  <div className="flex items-center gap-2.5">
                    <Icon className="h-4 w-4 text-[#DCE6F2]" />
                    <span className="text-xs font-semibold text-[#F5F6F8]">{ch.label}</span>
                  </div>
                  <div className="flex rounded-md border border-[#1f212e] bg-[#12131a] p-0.5">
                    {(["OFF", "SHADOW", "LIVE"] as ReleaseMode[]).map((mode) => (
                      <button
                        key={mode}
                        type="button"
                        disabled={disabled}
                        onClick={() => onChangeChannelMode(ch.id, mode)}
                        className={`rounded-sm px-2 py-1 font-mono text-[10px] transition disabled:cursor-not-allowed disabled:opacity-50 ${
                          effectiveMode === mode ? "bg-[#DCE6F2] font-semibold text-[#090a0d]" : "text-[#8B93A1] hover:text-[#F5F6F8]"
                        }`}
                      >{mode}</button>
                    ))}
                  </div>
                </div>
              );
            })}
          </div>
        </section>

        {/* Runtime Guarantees */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">3. Runtime Guarantees</h2>
              <p className="text-xs text-[#8B93A1]">Controls enforced by the AI service, not only this screen</p>
            </div>
            <ShieldAlert className="h-4 w-4 text-[#8B93A1]" />
          </div>

          <div className="space-y-2">
            {[
              { title: "Fail-closed configuration", desc: "A tenant without saved deployment settings defaults to Off." },
              { title: "Double delivery check", desc: "Mode is checked before processing and again immediately before sending." },
              { title: "Immutable audit entry", desc: "Every tenant or channel mode change records actor, reason, and previous state." },
            ].map((item) => (
              <div key={item.title} className="flex items-start gap-3 rounded-lg border border-[#1f212e] bg-[#0d0e12] p-3.5">
                <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-400" />
                <div>
                  <div className="text-xs font-semibold text-[#F5F6F8]">{item.title}</div>
                  <div className="mt-1 text-xs text-[#8B93A1]">{item.desc}</div>
                </div>
              </div>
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
