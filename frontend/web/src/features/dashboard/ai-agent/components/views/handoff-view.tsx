"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { Alert, Button, Input, InputNumber, Skeleton, Switch } from "antd";
import {
  ArrowRight,
  Check,
  CircleAlert,
  Inbox,
  MessageSquare,
  Route,
  ShieldCheck,
  UserRoundCheck,
} from "lucide-react";

import { toast } from "@/components/ui/toast";
import type { FinAiDeploymentChannel } from "@/services/fin-ai-deployment.service";
import { finAiHandoffService } from "@/services/fin-ai-handoff.service";
import { conversationService } from "@/services/conversation.service";

interface HandoffViewProps {
  workspaceId?: string | null;
  channels: FinAiDeploymentChannel[];
  onSetupChanged?: () => void;
}

const AUTOMATIC_HANDOFF_CASES = [
  [
    "Customer request remains unclear",
    "Fin asks follow-up questions first, then hands over once the limit is reached.",
  ],
  [
    "No matching help content",
    "Fin transfers to a teammate instead of guessing when no help article covers the question.",
  ],
  [
    "Sensitive or policy topics",
    "Requests matching your Team Handoff or Data Protection policies go directly to your team.",
  ],
  [
    "Complex multi-part requests",
    "Fin steps aside smoothly when a conversation needs human assistance to finish.",
  ],
] as const;

const CHANNEL_TYPE_LABELS: Record<string, string> = {
  EMAIL: "Email",
  FB_MESSENGER: "Facebook Messenger",
  WEB_WIDGET: "Web Chat Widget",
  TELEGRAM: "Telegram",
  ZALO_BOT: "Zalo Bot",
};

const CHANNEL_TYPE_SETTINGS_TABS: Record<string, string> = {
  EMAIL: "email",
  FB_MESSENGER: "facebook",
  INSTAGRAM: "instagram",
  WEB_WIDGET: "web-widget",
  TELEGRAM: "telegram",
  ZALO_BOT: "zalo-bot",
};

function formatChannelType(type: string): string {
  return CHANNEL_TYPE_LABELS[type] ?? type.replaceAll("_", " ");
}

function channelSettingsHref(channelType: string): string {
  const tab = CHANNEL_TYPE_SETTINGS_TABS[channelType] ?? "web-widget";
  const returnTo = encodeURIComponent("/dashboard/ai-agent?tab=handoff");
  return `/dashboard/settings?tab=${tab}&returnTo=${returnTo}`;
}

function targetInbox(channel: FinAiDeploymentChannel): string | null {
  return channel.targetInboxId;
}

export function HandoffView({ workspaceId, channels, onSetupChanged }: HandoffViewProps) {
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [configured, setConfigured] = useState(false);
  const [maxAttempts, setMaxAttempts] = useState(2);
  const [attachSummary, setAttachSummary] = useState(true);
  const [customerMessageEnabled, setCustomerMessageEnabled] = useState(true);
  const [customerMessage, setCustomerMessage] = useState(
    "Tôi đang chuyển bạn tới nhân viên hỗ trợ. Vui lòng chờ trong giây lát.",
  );
  const [inboxNames, setInboxNames] = useState<Record<string, string>>({});
  const [loadFailed, setLoadFailed] = useState(false);

  useEffect(() => {
    if (!workspaceId) return;
    let cancelled = false;
    finAiHandoffService
      .get()
      .then((result) => {
        if (cancelled) return;
        setConfigured(result.configured);
        setMaxAttempts(result.max_clarification_attempts);
        setAttachSummary(result.attach_conversation_summary);
        setCustomerMessageEnabled(result.customer_message_enabled);
        setCustomerMessage(result.customer_message);
        setLoadFailed(false);
      })
      .catch(() => {
        if (!cancelled) setLoadFailed(true);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [workspaceId]);

  useEffect(() => {
    if (!workspaceId) return;
    let cancelled = false;
    conversationService
      .getInboxesByTenant(workspaceId)
      .then((inboxes) => {
        if (cancelled) return;
        setInboxNames(
          Object.fromEntries(inboxes.map((inbox) => [inbox.id, inbox.name])),
        );
      })
      .catch(() => {
        if (!cancelled) setInboxNames({});
      });
    return () => {
      cancelled = true;
    };
  }, [workspaceId]);

  const routedCount = useMemo(
    () =>
      channels.filter((channel) => channel.isActive && targetInbox(channel))
        .length,
    [channels],
  );
  const activeChannelCount = useMemo(
    () => channels.filter((channel) => channel.isActive).length,
    [channels],
  );

  const save = async () => {
    setSaving(true);
    try {
      const result = await finAiHandoffService.update(
        maxAttempts,
        attachSummary,
        customerMessageEnabled,
        customerMessage,
      );
      setConfigured(result.configured);
      onSetupChanged?.();
      toast.success("Handoff settings saved.");
    } catch {
      toast.error("Handoff settings could not be saved.");
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <div className="p-8">
        <Skeleton active paragraph={{ rows: 8 }} />
      </div>
    );
  }

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      <div className="flex flex-col gap-4 border-b border-white/[0.07] pb-6 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <div className="text-xs text-[#8B93A1]">Train Fin</div>
          <h1 className="mt-1 text-xl font-semibold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Team handoff
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm leading-relaxed text-[#8B93A1]">
            Choose when Fin hands a conversation over to your support team and
            what context teammates receive.
          </p>
        </div>

        <div className="flex items-center gap-3 shrink-0">
          <span
            className={`rounded-full border px-2.5 py-1 text-[11px] font-medium ${
              configured
                ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                : "border-amber-500/20 bg-amber-500/10 text-amber-200"
            }`}
          >
            {configured ? "Configured" : "Needs setup"}
          </span>
          <Button
            type="primary"
            loading={saving}
            onClick={() => void save()}
            className="bg-[#F5F6F8]! hover:bg-white! text-[#0B0D12]! font-medium! h-9! px-4! rounded-lg! border-0! transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] cursor-pointer"
          >
            Save settings
          </Button>
        </div>
      </div>

      {loadFailed && (
        <Alert
          type="error"
          showIcon
          title="Could not load saved handoff settings. Showing default settings."
          className="rounded-xl! border-red-500/25! bg-red-500/10! text-red-200!"
        />
      )}

      <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_minmax(320px,0.72fr)]">
        {/* Left: Handoff preferences */}
        <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6 space-y-4">
          <div className="flex items-start gap-3">
            <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-white/[0.08] bg-[#161922] text-[#8B93A1]">
              <Route className="h-4 w-4" />
            </span>
            <div>
              <h2 className="text-sm font-medium text-[#F5F6F8]">
                Follow-up &amp; handoff settings
              </h2>
              <p className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
                Decide how many times Fin should clarify before bringing in a
                teammate.
              </p>
            </div>
          </div>

          <div className="mt-4 flex items-center justify-between gap-4 rounded-lg border border-white/[0.06] bg-[#161922]/70 p-4">
            <div>
              <div className="text-xs sm:text-sm font-medium text-[#F5F6F8]">
                Follow-up questions before handoff
              </div>
              <div className="mt-1 text-xs text-[#8B93A1]">
                Set to 0 to transfer right away if Fin is not sure of the
                answer.
              </div>
            </div>
            <InputNumber
              min={0}
              max={5}
              value={maxAttempts}
              onChange={(value) => setMaxAttempts(value ?? 0)}
              className="w-20 bg-[#0B0D12]! border-white/[0.1]! hover:border-white/[0.2]! focus:border-[#DCE6F2]! text-xs! text-[#F5F6F8]! rounded-lg! [&_.ant-input-number-input]:text-[#F5F6F8]!"
            />
          </div>

          <div className="flex items-center justify-between gap-5 rounded-lg border border-white/[0.06] bg-[#161922]/70 p-4">
            <div>
              <div className="flex items-center gap-2 text-xs sm:text-sm font-medium text-[#F5F6F8]">
                <UserRoundCheck className="h-4 w-4 text-[#8B93A1]" />
                Include conversation summary for teammates
              </div>
              <div className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
                Add an internal note summarizing what the customer asked and why
                Fin transferred the chat.
              </div>
            </div>
            <Switch checked={attachSummary} onChange={setAttachSummary} />
          </div>

          <div className="rounded-lg border border-white/[0.06] bg-[#161922]/70 p-4">
            <div className="flex items-start justify-between gap-5">
              <div>
                <div className="flex items-center gap-2 text-xs sm:text-sm font-medium text-[#F5F6F8]">
                  <MessageSquare className="h-4 w-4 text-[#8B93A1]" />
                  Message sent to customer during handoff
                </div>
                <div className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
                  Send a short reply letting the customer know a teammate is
                  taking over.
                </div>
              </div>
              <Switch
                checked={customerMessageEnabled}
                onChange={setCustomerMessageEnabled}
              />
            </div>
            <Input.TextArea
              className="mt-3 bg-[#0B0D12]! border-white/[0.08]! hover:border-white/[0.16]! focus:border-[#DCE6F2]! text-xs! text-[#F5F6F8]! rounded-lg! placeholder:text-[#8B93A1]! transition-colors duration-150 ease-out"
              rows={3}
              maxLength={500}
              disabled={!customerMessageEnabled}
              value={customerMessage}
              onChange={(event) => setCustomerMessage(event.target.value)}
              aria-label="Customer handoff message"
            />
            {(!customerMessageEnabled || !customerMessage.trim()) && (
              <p className="mt-2 text-[11px] text-amber-300/90">
                Required before going live: keep this customer handoff message enabled and non-empty.
              </p>
            )}
          </div>
        </section>

        {/* Right: Automatic handoff behavior */}
        <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6">
          <div className="flex items-start gap-3">
            <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-white/[0.08] bg-[#161922] text-[#8B93A1]">
              <ShieldCheck className="h-4 w-4" />
            </span>
            <div>
              <h2 className="text-sm font-medium text-[#F5F6F8]">
                When Fin hands over automatically
              </h2>
              <p className="mt-1 text-xs text-[#8B93A1]">
                Fin also transfers conversations automatically in these
                situations:
              </p>
            </div>
          </div>

          <div className="mt-4 space-y-3">
            {AUTOMATIC_HANDOFF_CASES.map(([title, description]) => (
              <div
                key={title}
                className="flex gap-3 border-t border-white/[0.06] pt-3 first:border-0 first:pt-0"
              >
                <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400/90" />
                <div>
                  <div className="text-xs font-medium text-[#F5F6F8]">
                    {title}
                  </div>
                  <p className="mt-0.5 text-[11px] leading-relaxed text-[#8B93A1]">
                    {description}
                  </p>
                </div>
              </div>
            ))}
          </div>
        </section>
      </div>

      {/* Bottom: Channel routing */}
      <section className="overflow-hidden rounded-xl border border-white/[0.07] bg-[#12151C]">
        <div className="flex flex-col gap-2 border-b border-white/[0.06] p-5 sm:flex-row sm:items-center sm:justify-between sm:px-6">
          <div className="flex items-start gap-3">
            <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-white/[0.08] bg-[#161922] text-[#8B93A1]">
              <Inbox className="h-4 w-4" />
            </span>
            <div>
              <h2 className="text-sm font-medium text-[#F5F6F8]">
                Where conversations are routed
              </h2>
              <p className="mt-1 text-xs text-[#8B93A1]">
                Transferred conversations go to the team inbox assigned to each
                support channel.
              </p>
            </div>
          </div>
          <span className="text-xs text-[#8B93A1] tabular-nums">
            {routedCount} of {activeChannelCount} active{" "}
            {activeChannelCount === 1 ? "channel" : "channels"} ready
          </span>
        </div>

        {channels.length ? (
          <div className="divide-y divide-white/[0.06]">
            {channels.map((channel) => {
              const inboxId = targetInbox(channel);
              const ready = channel.isActive && Boolean(inboxId);
              const href = channelSettingsHref(channel.channelType);
              return (
                <Link
                  key={channel.id}
                  href={href}
                  className="group grid gap-2 px-5 py-3.5 sm:grid-cols-[1fr_170px_1.2fr_20px] sm:items-center sm:px-6 hover:bg-[#161922] transition-colors duration-150 ease-out"
                >
                  <div>
                    <div className="text-xs sm:text-sm font-medium text-[#F5F6F8] group-hover:text-white">
                      {channel.displayName}
                    </div>
                    <div className="mt-0.5 text-xs text-[#8B93A1]">
                      {formatChannelType(channel.channelType)}
                    </div>
                  </div>
                  <div>
                    <span
                      className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                        ready
                          ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                          : "border-amber-500/20 bg-amber-500/10 text-amber-200"
                      }`}
                    >
                      {ready ? (
                        <Check className="h-3 w-3" />
                      ) : (
                        <CircleAlert className="h-3 w-3" />
                      )}
                      {ready
                        ? "Ready"
                        : channel.isActive
                          ? "Inbox needed"
                          : "Paused"}
                    </span>
                  </div>
                  <div
                    className={`truncate text-xs ${
                      inboxId
                        ? "text-[#9BA3B2]"
                        : "text-amber-200/90 group-hover:text-amber-100"
                    }`}
                  >
                    {inboxId
                      ? (inboxNames[inboxId] ?? "Assigned team inbox")
                      : "Assign an inbox in Channel settings"}
                  </div>
                  <ArrowRight className="hidden sm:block h-3.5 w-3.5 text-[#7D8594] transition-transform duration-150 group-hover:translate-x-0.5 group-hover:text-[#F5F6F8]" />
                </Link>
              );
            })}
          </div>
        ) : (
          <div className="p-8 text-center text-xs sm:text-sm text-[#8B93A1]">
            <p>Connect a support channel before setting up team handoff.</p>
            <Link
              href={channelSettingsHref("WEB_WIDGET")}
              className="mt-3 inline-flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/[0.04] px-3 py-1.5 text-xs font-medium text-slate-200 transition hover:bg-white/[0.08] hover:text-white"
            >
              <span>Open Channel settings</span>
              <ArrowRight className="h-3.5 w-3.5" />
            </Link>
          </div>
        )}
      </section>
    </div>
  );
}
