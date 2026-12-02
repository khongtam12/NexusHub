"use client";

import { useState, useEffect, useCallback } from "react";
import { ChevronRight, Loader2 } from "lucide-react";
import { useAuthStore } from "@/stores/auth-store";
import { ApiError } from "@/services/api";
import { toast } from "@/components/ui/toast";
import { WorkspaceEmailCard } from "./WorkspaceEmailCard";
import { SettingSection } from "./SettingSection";
import { SettingRow, LinkAction } from "./SettingRow";
import { ToggleSwitch } from "./ToggleSwitch";
import { channelSettingsService } from "@/services/channel-settings.service";
import { ticketService, type TicketType } from "@/services/ticket.service";
import Link from "next/link";

type ClosedReplyPolicy = "REOPEN" | "CREATE_NEW";

export function EmailSettingsTab() {
  const user = useAuthStore((s) => s.user);
  const tenantId = user?.lastActiveTenantId ?? "";

  const [settings, setSettings] = useState<Record<string, unknown>>({});
  const [isLoading, setIsLoading] = useState(true);
  const [savingKey, setSavingKey] = useState<string | null>(null);
  const [ticketTypes, setTicketTypes] = useState<TicketType[]>([]);

  const loadEmailSettings = useCallback(async () => {
    if (!tenantId) {
      setIsLoading(false);
      return;
    }
    try {
      const [settingsData, types] = await Promise.all([
        channelSettingsService.getSettings(tenantId, "EMAIL"),
        ticketService.listTypes(true).catch(() => [] as TicketType[]),
      ]);
      setTicketTypes(types);
      setSettings(settingsData.settings ?? {});
    } catch {
      toast.error("Failed to load email settings.");
    } finally {
      setIsLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    loadEmailSettings();
  }, [loadEmailSettings]);

  const autoReplyEnabled = Boolean(settings.autoReplyEnabled);
  const convertToTickets = Boolean(settings.convertToTickets);
  const defaultTicketType = typeof settings.defaultTicketType === "string" ? settings.defaultTicketType : undefined;
  const closedReplyPolicy: ClosedReplyPolicy =
    settings.replyClosedConversationPolicy === "CREATE_NEW" ? "CREATE_NEW" : "REOPEN";

  const handleToggleAutoReply = async (enabled: boolean) => {
    const previous = autoReplyEnabled;
    setSettings((current) => ({ ...current, autoReplyEnabled: enabled }));
    setSavingKey("autoReplyEnabled");
    try {
      const data = await channelSettingsService.updateAutoReplyEnabled(tenantId, "EMAIL", enabled);
      setSettings((current) => ({ ...current, ...(data.settings ?? {}) }));
      toast.success(enabled ? "Auto replies enabled." : "Auto replies disabled.");
    } catch {
      setSettings((current) => ({ ...current, autoReplyEnabled: previous }));
      toast.error("Failed to update auto reply setting.");
    } finally {
      setSavingKey(null);
    }
  };

  const saveSetting = async (key: string, value: unknown) => {
    if (!tenantId) return;
    const previous = settings[key];
    setSettings((current) => ({ ...current, [key]: value }));
    setSavingKey(key);
    try {
      const data = await channelSettingsService.updateSettings(tenantId, "EMAIL", { [key]: value });
      setSettings((current) => ({ ...current, ...(data.settings ?? {}) }));
      toast.success("Settings updated successfully");
    } catch (error) {
      setSettings((current) => ({ ...current, [key]: previous }));
      toast.error(error instanceof ApiError ? error.message : "Failed to save settings");
    } finally {
      setSavingKey(null);
    }
  };

  if (isLoading) {
    return (
      <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
        <Loader2 className="w-6 h-6 animate-spin text-orange-500" />
        <span>Loading email settings...</span>
      </div>
    );
  }

  return (
    <div className="space-y-6 pb-8">
      {/* Workspace Email Address Card */}
      <WorkspaceEmailCard tenantId={tenantId} />

      {/* Reply settings */}
      <SettingSection title="Reply settings">
        <SettingRow
          title="Auto-replies"
          description="Set up automatic replies to emails and set response time expectations."
          control={
            <div className="flex flex-col items-start md:items-end gap-2.5">
              <ToggleSwitch
                enabled={autoReplyEnabled}
                saving={savingKey === "autoReplyEnabled"}
                onChange={handleToggleAutoReply}
              />
              <Link
                href="/dashboard/settings?tab=email-rules"
                className="flex items-center gap-1.5 text-xs font-semibold text-orange-400 hover:text-orange-300 transition"
              >
                <span>Configure auto-reply rules &amp; templates</span>
                <ChevronRight className="w-3.5 h-3.5" />
              </Link>
              {autoReplyEnabled && (
                <div className="mt-1 flex items-start gap-2 p-3 bg-[#090a0d] border border-slate-800 rounded-xl max-w-sm text-xs text-slate-300">
                  <span className="text-orange-400 font-bold">ℹ</span>
                  <span>If you have any Workflows which use email as a channel, email reply will be automatically overridden.</span>
                </div>
              )}
            </div>
          }
        />

        <SettingRow
          title="Replies to closed conversations"
          description="Choose what happens when a customer replies to an email conversation that is already closed."
          control={
            <div className="flex flex-col gap-3 text-xs text-[#D0D1D6]">
              <ClosedReplyOption
                value="REOPEN"
                selected={closedReplyPolicy}
                saving={savingKey === "replyClosedConversationPolicy"}
                title="Reopen the conversation"
                description="The reply goes back into the same conversation and it returns to the queue."
                onSelect={(policy) => saveSetting("replyClosedConversationPolicy", policy)}
              />
              <ClosedReplyOption
                value="CREATE_NEW"
                selected={closedReplyPolicy}
                saving={savingKey === "replyClosedConversationPolicy"}
                title="Start a new conversation"
                description="The closed conversation stays closed and the reply opens a new one."
                onSelect={(policy) => saveSetting("replyClosedConversationPolicy", policy)}
              />
            </div>
          }
        />
      </SettingSection>

      {/* Conversation settings */}
      <SettingSection title="Conversation settings">
        <SettingRow
          title="Conversation history"
          description="Turn on conversation history to show the current message and all previous messages in a conversation."
          comingSoon
          control={<ToggleSwitch enabled={false} disabled label="Include conversation history in replies" onChange={() => {}} />}
        />

        <SettingRow
          title="Convert all inbound emails to tickets"
          description="Automatically convert emails to tickets for streamlined issue handling. Automatically created tickets won't have attributes filled in, even if they're required."
          control={
            <div className="flex flex-col items-start md:items-end gap-3">
              <ToggleSwitch
                enabled={convertToTickets}
                label="Convert inbound emails to tickets"
                saving={savingKey === "convertToTickets"}
                onChange={(v) => saveSetting("convertToTickets", v)}
              />
              {convertToTickets && (
                <DefaultTicketTypePicker
                  types={ticketTypes}
                  value={defaultTicketType}
                  saving={savingKey === "defaultTicketType"}
                  onChange={(id) => saveSetting("defaultTicketType", id)}
                />
              )}
            </div>
          }
        />

        <SettingRow
          title="Detect customers in forwarded emails"
          description="When a teammate forwards a customer's email to your support address, automatically detect the customer's email address and add it to the conversation."
          comingSoon
          control={<ToggleSwitch enabled={false} disabled label="Enable auto-detection of customer emails" onChange={() => {}} />}
        />

        <SettingRow
          title="Split conversations on subject change"
          description="When enabled, emails with a different subject line will create a new conversation instead of threading into the existing one."
          comingSoon
          control={<ToggleSwitch enabled={false} disabled label="Create new conversations when email subject changes" onChange={() => {}} />}
        />

        <SettingRow
          title="Ignored addresses"
          description="Prevent your email addresses from being incorrectly added to conversations as users."
          comingSoon
          control={<LinkAction label="Configure ignored addresses" disabled />}
        />

        <SettingRow
          title="Trusted senders"
          description="Emails from these addresses or domains will not be marked as spam."
          comingSoon
          control={<LinkAction label="Configure trusted senders" disabled />}
        />
      </SettingSection>

      {/* Signatures */}
      <SettingSection title="Signatures">
        <SettingRow
          title="Email signatures"
          description="Customize the email signature for your business. This signature will be applied to all support emails written by your team inbox, including replies. Learn more."
          comingSoon
          control={<LinkAction label="Customize default signature" disabled />}
        />
      </SettingSection>

      {/* Notifications */}
      <SettingSection title="Notifications">
        <SettingRow
          title="Deliverability notifications"
          description="Control which teammates are notified about email deliverability issues."
          comingSoon
          control={<LinkAction label="Configure deliverability notifications" disabled />}
        />

        <SettingRow
          title="Email notifications"
          description="Control when you want to send updates to your customers when they go offline."
          comingSoon
          control={
            <div className="flex flex-col gap-3 items-start md:items-end">
              <ToggleSwitch
                enabled={false}
                disabled
                label="Conversation updates"
                sublabel="Share conversation updates by email when customers go offline."
                onChange={() => {}}
              />
              <ToggleSwitch
                enabled={false}
                disabled
                label="Ticket updates"
                sublabel="Share status updates for shared tickets by email."
                onChange={() => {}}
              />
            </div>
          }
        />
      </SettingSection>

      {/* Media, links and docs */}
      <SettingSection title="Media, links and docs">
        <SettingRow
          title="Sending files"
          description="For outbound emails and replying to inbound emails, choose how to send files."
          comingSoon
          control={
            <div className="flex flex-col gap-3 text-xs text-[#D0D1D6]">
              <label className="flex items-start gap-2.5 cursor-not-allowed opacity-50">
                <input type="radio" name="fileHosting" checked disabled readOnly className="mt-0.5 accent-[#F48A5B]" />
                <div>
                  <span className="font-bold text-white">Hosted (recommended)</span>
                  <p className="text-[12px] text-[#A1A3AF] leading-tight mt-0.5">
                    Files are hosted and sent as links. There&apos;s no size limit.
                  </p>
                </div>
              </label>

              <label className="flex items-start gap-2.5 cursor-not-allowed opacity-50">
                <input type="radio" name="fileHosting" checked={false} disabled readOnly className="mt-0.5 accent-[#F48A5B]" />
                <div>
                  <span className="font-bold text-white">Attached</span>
                  <p className="text-[12px] text-[#A1A3AF] leading-tight mt-0.5">
                    Files are sent as email attachments. Max 25MB per email.
                  </p>
                </div>
              </label>
            </div>
          }
        />
      </SettingSection>
    </div>
  );
}

function DefaultTicketTypePicker({
  types,
  value,
  saving,
  onChange,
}: {
  types: TicketType[];
  value?: string;
  saving: boolean;
  onChange: (id: string) => void;
}) {
  if (types.length === 0) {
    return (
      <p className="max-w-xs pt-1 text-xs text-amber-300 md:text-right">
        No active ticket types yet, so emails will not automatically become tickets.{" "}
        <Link href="/dashboard/settings?tab=tickets" className="text-sky-400 underline">
          Create ticket type
        </Link>
      </p>
    );
  }
  const selected = types.some((type) => type.id === value) ? value : "";
  return (
    <div className="flex flex-col items-start gap-1 pt-1 md:items-end">
      <div className="flex items-center gap-2">
        <label htmlFor="default-ticket-type" className="text-xs text-[#B8BBC4]">
          Choose default ticket type
        </label>
        <select
          id="default-ticket-type"
          value={selected}
          disabled={saving}
          onChange={(e) => e.target.value && onChange(e.target.value)}
          className="bg-[#2A2D37] border border-[#3E4250] text-white text-xs rounded-lg px-3 py-1.5 focus:outline-none cursor-pointer disabled:opacity-60"
        >
          {!selected && <option value="">Select ticket type</option>}
          {types.map((type) => (
            <option key={type.id} value={type.id}>
              {`${type.icon || "🎟️"} ${type.name}`}
            </option>
          ))}
        </select>
      </div>
      {!selected && (
        <span className="text-xs text-amber-300">No ticket type selected (or the previous type was disabled/deleted), so emails will not automatically become tickets.</span>
      )}
    </div>
  );
}

function ClosedReplyOption({
  value,
  selected,
  saving,
  title,
  description,
  onSelect,
}: {
  value: ClosedReplyPolicy;
  selected: ClosedReplyPolicy;
  saving: boolean;
  title: string;
  description: string;
  onSelect: (policy: ClosedReplyPolicy) => void;
}) {
  return (
    <label className={`flex items-start gap-2.5 ${saving ? "cursor-wait opacity-60" : "cursor-pointer"}`}>
      <input
        type="radio"
        name="closedReplyPolicy"
        checked={selected === value}
        disabled={saving}
        onChange={() => onSelect(value)}
        className="mt-0.5 accent-[#F48A5B]"
      />
      <div>
        <span className="font-bold text-white">{title}</span>
        <p className="text-[12px] text-[#A1A3AF] leading-tight mt-0.5 max-w-xs">{description}</p>
      </div>
    </label>
  );
}
