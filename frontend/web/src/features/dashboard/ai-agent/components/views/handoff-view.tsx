"use client";

import { useEffect, useMemo, useState } from "react";
import { Alert, Button, Input, InputNumber, Skeleton, Switch } from "antd";
import { Check, CircleAlert, Inbox, Route, ShieldCheck, UserRoundCheck } from "lucide-react";

import { toast } from "@/components/ui/toast";
import type { ChannelResponse } from "@/services/channel.service";
import { finAiHandoffService } from "@/services/fin-ai-handoff.service";
import { conversationService } from "@/services/conversation.service";

interface HandoffViewProps {
  workspaceId?: string | null;
  channels: ChannelResponse[];
}

const safeguards = [
  ["Low-confidence answer", "Clarify first, then hand over when the retry limit is reached."],
  ["No grounded knowledge", "Transfer instead of inventing an answer without verified sources."],
  ["Safety or policy boundary", "Route restricted and sensitive requests to a person."],
  ["Repeated unresolved tasks", "Stop the bot loop when every task requires escalation."],
] as const;

function targetInbox(channel: ChannelResponse): string | null {
  const value = (channel.config as Record<string, unknown> | undefined)?.targetInboxId;
  return typeof value === "string" && value.trim() ? value.trim() : null;
}

export function HandoffView({ workspaceId, channels }: HandoffViewProps) {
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
    finAiHandoffService.get()
      .then((result) => {
        if (cancelled) return;
        setConfigured(result.configured);
        setMaxAttempts(result.max_clarification_attempts);
        setAttachSummary(result.attach_conversation_summary);
        setCustomerMessageEnabled(result.customer_message_enabled);
        setCustomerMessage(result.customer_message);
        setLoadFailed(false);
      })
      .catch(() => { if (!cancelled) setLoadFailed(true); })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, [workspaceId]);

  useEffect(() => {
    if (!workspaceId) return;
    let cancelled = false;
    conversationService.getInboxesByTenant(workspaceId)
      .then((inboxes) => {
        if (cancelled) return;
        setInboxNames(Object.fromEntries(inboxes.map((inbox) => [inbox.id, inbox.name])));
      })
      .catch(() => { if (!cancelled) setInboxNames({}); });
    return () => { cancelled = true; };
  }, [workspaceId]);

  const routedCount = useMemo(
    () => channels.filter((channel) => channel.isActive && targetInbox(channel)).length,
    [channels],
  );

  const save = async () => {
    setSaving(true);
    try {
      const result = await finAiHandoffService.update(
        maxAttempts, attachSummary, customerMessageEnabled, customerMessage,
      );
      setConfigured(result.configured);
      toast.success("Handoff safeguards saved.");
    } catch {
      toast.error("Handoff safeguards could not be saved.");
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return <div className="p-8"><Skeleton active paragraph={{ rows: 8 }} /></div>;
  }

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl text-[#B5BBC5]">
      <div className="flex flex-col gap-4 border-b border-[#242A35] pb-5 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-[#F5F6F8]">Human handoff</h1>
          <p className="mt-1 max-w-2xl text-sm leading-relaxed">
            Control when Fin stops clarifying and what context the receiving support team gets.
          </p>
        </div>
        <div className="flex items-center gap-3">
          <span className={`rounded-full border px-2.5 py-1 text-xs ${configured ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-300" : "border-amber-500/30 bg-amber-500/10 text-amber-300"}`}>
            {configured ? "Configured" : "Setup required"}
          </span>
          <Button type="primary" loading={saving} onClick={() => void save()} className="!bg-[#6F6BEF]">
            Save safeguards
          </Button>
        </div>
      </div>

      {loadFailed && <Alert type="error" showIcon title="Handoff settings could not be loaded. Existing runtime defaults are shown." />}

      <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_minmax(320px,0.72fr)]">
        <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5 sm:p-6">
          <div className="flex items-start gap-3">
            <Route className="mt-0.5 h-5 w-5 text-[#8F8CF4]" />
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">Clarification limit</h2>
              <p className="mt-1 text-xs leading-5 text-[#929AA8]">After this many clarification replies, Fin transfers the conversation instead of asking again.</p>
            </div>
          </div>
          <div className="mt-5 flex items-center justify-between rounded-lg border border-[#2A303C] bg-[#0D1016] p-4">
            <div>
              <div className="text-sm font-medium text-[#F5F6F8]">Maximum clarification attempts</div>
              <div className="mt-1 text-xs text-[#7F8795]">Set 0 to transfer immediately when evidence is insufficient.</div>
            </div>
            <InputNumber min={0} max={5} value={maxAttempts} onChange={(value) => setMaxAttempts(value ?? 0)} className="w-20" />
          </div>

          <div className="mt-4 flex items-center justify-between gap-5 rounded-lg border border-[#2A303C] bg-[#0D1016] p-4">
            <div>
              <div className="flex items-center gap-2 text-sm font-medium text-[#F5F6F8]"><UserRoundCheck className="h-4 w-4" /> Attach AI transfer summary</div>
              <div className="mt-1 text-xs leading-5 text-[#7F8795]">Include the customer question, handoff reason, and task outcomes in the internal inbox note.</div>
            </div>
            <Switch checked={attachSummary} onChange={setAttachSummary} />
          </div>

          <div className="mt-4 rounded-lg border border-[#2A303C] bg-[#0D1016] p-4">
            <div className="flex items-start justify-between gap-5">
              <div>
                <div className="text-sm font-medium text-[#F5F6F8]">Notify the customer</div>
                <div className="mt-1 text-xs leading-5 text-[#7F8795]">Send one public message after Fin locks the conversation for human support.</div>
              </div>
              <Switch checked={customerMessageEnabled} onChange={setCustomerMessageEnabled} />
            </div>
            <Input.TextArea
              className="mt-3"
              rows={3}
              maxLength={500}
              disabled={!customerMessageEnabled}
              value={customerMessage}
              onChange={(event) => setCustomerMessage(event.target.value)}
              aria-label="Customer handoff message"
            />
          </div>
        </section>

        <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5 sm:p-6">
          <div className="flex items-start gap-3">
            <ShieldCheck className="mt-0.5 h-5 w-5 text-[#8F8CF4]" />
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">Built-in transfer safeguards</h2>
              <p className="mt-1 text-xs text-[#929AA8]">These protections are enforced by the answer pipeline.</p>
            </div>
          </div>
          <div className="mt-4 space-y-3">
            {safeguards.map(([title, description]) => (
              <div key={title} className="flex gap-3 border-t border-[#242A35] pt-3 first:border-0 first:pt-0">
                <Check className="mt-0.5 h-4 w-4 shrink-0 text-[#2CC9A1]" />
                <div><div className="text-xs font-semibold text-[#E7E9ED]">{title}</div><p className="mt-0.5 text-[11px] leading-4 text-[#7F8795]">{description}</p></div>
              </div>
            ))}
          </div>
        </section>
      </div>

      <section className="overflow-hidden rounded-xl border border-[#242A35] bg-[#141820]">
        <div className="flex items-center justify-between border-b border-[#242A35] p-5 sm:px-6">
          <div className="flex items-start gap-3"><Inbox className="mt-0.5 h-5 w-5 text-[#8F8CF4]" /><div><h2 className="text-sm font-semibold text-[#F5F6F8]">Channel inbox routing</h2><p className="mt-1 text-xs text-[#929AA8]">Handoffs stay in the team inbox already assigned to each channel.</p></div></div>
          <span className="text-xs text-[#929AA8]">{routedCount}/{channels.filter((channel) => channel.isActive).length} active channels ready</span>
        </div>
        {channels.length ? (
          <div className="divide-y divide-[#242A35]">
            {channels.map((channel) => {
              const inboxId = targetInbox(channel);
              const ready = channel.isActive && Boolean(inboxId);
              return <div key={channel.id} className="grid gap-2 px-5 py-4 sm:grid-cols-[1fr_170px_1.2fr] sm:items-center sm:px-6"><div><div className="text-sm font-medium text-[#F5F6F8]">{channel.displayName}</div><div className="mt-0.5 text-xs text-[#7F8795]">{channel.channelType.replaceAll("_", " ")}</div></div><div className={`flex items-center gap-1.5 text-xs ${ready ? "text-emerald-300" : "text-amber-300"}`}>{ready ? <Check className="h-3.5 w-3.5" /> : <CircleAlert className="h-3.5 w-3.5" />}{ready ? "Ready" : channel.isActive ? "Inbox missing" : "Channel inactive"}</div><div className="truncate text-xs text-[#929AA8]">{inboxId ? (inboxNames[inboxId] ?? "Assigned team inbox") : "Assign an inbox in Channel settings"}</div></div>;
            })}
          </div>
        ) : <div className="p-8 text-center text-sm text-[#7F8795]">Connect a channel before enabling customer-facing handoff.</div>}
      </section>
    </div>
  );
}
