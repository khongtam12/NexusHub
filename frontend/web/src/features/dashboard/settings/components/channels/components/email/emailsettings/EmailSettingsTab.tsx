"use client";

import { useState, useEffect, useCallback } from "react";
import { Loader2 } from "lucide-react";
import { useAuthStore } from "@/stores/auth-store";
import { ApiError } from "@/services/api";
import { channelService, ChannelResponse, ChannelConfig } from "@/services/channel.service";
import { toast } from "@/components/ui/toast";
import { WorkspaceEmailCard } from "./WorkspaceEmailCard";
import { SettingSection } from "./SettingSection";
import { SettingRow, LinkAction } from "./SettingRow";
import { ToggleSwitch } from "./ToggleSwitch";
import { AutoReplyDrawer } from "./auto-reply";
import { channelSettingsService } from "@/services/channel-settings.service";
import { ticketService, type TicketType } from "@/services/ticket.service";
import Link from "next/link";

export function EmailSettingsTab() {
  const user = useAuthStore((s) => s.user);
  const tenantId = user?.lastActiveTenantId ?? "";

  const [emailChannel, setEmailChannel] = useState<ChannelResponse | null>(null);
  const [config, setConfig] = useState<ChannelConfig>({
    markAutoresponderAsSpam: true,
    emailNotifConversationUpdates: true,
    emailNotifTicketUpdates: true,
    fileHostingMode: "HOSTED",
  });
  const [isLoading, setIsLoading] = useState(true);
  const [savingKey, setSavingKey] = useState<string | null>(null);
  const [showAutoReplyModal, setShowAutoReplyModal] = useState(false);
  const [emailSettings, setEmailSettings] = useState<Record<string, unknown>>({});
  const [autoReplyEnabled, setAutoReplyEnabled] = useState(false);
  const [loadingAutoReplySetting, setLoadingAutoReplySetting] = useState(false);
  const [ticketTypes, setTicketTypes] = useState<TicketType[]>([]);

  const loadEmailSettings = useCallback(async () => {
    if (!tenantId) {
      setIsLoading(false);
      return;
    }

    setIsLoading(true);
    try {
      const [channels, settingsData, types] = await Promise.all([
        channelService.getEmailChannelsByTenant(tenantId),
        channelSettingsService.getSettings(tenantId, "EMAIL"),
        // Không tải được loại ticket thì chỉ ô chọn loại trống, các cài đặt khác vẫn dùng được.
        ticketService.listTypes(true).catch(() => [] as TicketType[]),
      ]);
      setTicketTypes(types);

      const firstChannel = channels[0] as unknown as ChannelResponse | undefined;
      setEmailChannel(firstChannel ?? null);

      if (firstChannel?.config) {
        setConfig((current) => ({
          ...current,
          ...(firstChannel.config as ChannelConfig),
        }));
      }

      setEmailSettings(settingsData.settings ?? {});
      setAutoReplyEnabled(Boolean(settingsData.settings?.autoReplyEnabled));
    } catch {
      toast.error("Failed to load email settings.");
    } finally {
      setIsLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    loadEmailSettings();
  }, [loadEmailSettings]);


  const handleToggleAutoReply = async (enabled: boolean) => {
    const previous = autoReplyEnabled;
    try {
      setLoadingAutoReplySetting(true);


      setAutoReplyEnabled(enabled);

      const data = await channelSettingsService.updateAutoReplyEnabled(
        tenantId,
        "EMAIL",
        enabled
      );

      setEmailSettings(data.settings ?? {});
      setAutoReplyEnabled(Boolean(data.settings?.autoReplyEnabled));

      toast.success(enabled ? "Auto replies enabled." : "Auto replies disabled.");
    } catch {
      setAutoReplyEnabled(previous);
      toast.error("Failed to update auto reply setting.");
    } finally {
      setLoadingAutoReplySetting(false);
    }
  };

  const saveSetting = useCallback(
    async (key: keyof ChannelConfig, value: unknown) => {
      const prev = config[key];
      setConfig((c) => ({ ...c, [key]: value }));
      setSavingKey(key);

      if (emailChannel) {
        try {
          const updated = await channelService.updateChannel(emailChannel.id, {
            config: { ...config, [key]: value },
          });
          setConfig((c) => ({ ...c, ...updated.config }));
          toast.success("Settings updated successfully");
        } catch (error) {
          setConfig((c) => ({ ...c, [key]: prev }));
          toast.error(
            error instanceof ApiError
              ? error.message
              : "Failed to save settings"
          );
        } finally {
          setSavingKey(null);
        }
      } else {
        // Fallback local save feedback if no channel created yet
        setTimeout(() => {
          setSavingKey(null);
          toast.success("Default configuration updated");
        }, 300);
      }
    },
    [emailChannel, config]
  );

  if (isLoading) {
    return (
      <div className="flex items-center justify-center py-24">
        <Loader2 className="w-6 h-6 animate-spin text-[#F48A5B]" />
      </div>
    );
  }

  return (
    <div className="py-2 space-y-6 pb-12">
      {/* Workspace Email Address Card */}
      <WorkspaceEmailCard tenantId={tenantId} />

      {/* Reply settings */}
      <SettingSection title="Reply settings">
        <SettingRow
          title="Auto-replies"
          description="Set up automatic replies to emails and set response time expectations. Learn more."
          control={
            <div className="flex flex-col items-start md:items-end gap-2.5">
              <ToggleSwitch
                enabled={autoReplyEnabled}
                saving={loadingAutoReplySetting}
                onChange={handleToggleAutoReply}
              />
              <LinkAction label="Configure auto reply" onClick={() => setShowAutoReplyModal(true)} />
              {autoReplyEnabled && (
                <div className="mt-1 flex items-start gap-2 p-3 bg-[#232632] border border-[#3A3D4B] rounded-xl max-w-sm text-[12px] text-[#D0D1D6]">
                  <span className="text-[#F48A5B] font-bold">ℹ</span>
                  <span>If you have any Workflows which use email as a channel, email reply will be automatically overridden.</span>
                </div>
              )}
            </div>
          }
        />

        <SettingRow
          title="Autoresponders"
          description="Make sure autoresponder emails from customers go straight to your spam."
          control={
            <ToggleSwitch
              enabled={config.markAutoresponderAsSpam !== false}
              label="Mark autoresponder emails as spam"
              saving={savingKey === "markAutoresponderAsSpam"}
              onChange={(v) => saveSetting("markAutoresponderAsSpam", v)}
            />
          }
        />

        <SettingRow
          title="Replies to closed conversations"
          description="When a customer responds to a closed conversation, create a new conversation."
          control={
            <ToggleSwitch
              enabled={!!config.createConvOnClosedReply}
              label="Create new conversations when customers reply to closed conversations"
              saving={savingKey === "createConvOnClosedReply"}
              onChange={(v) => saveSetting("createConvOnClosedReply", v)}
            />
          }
        />
      </SettingSection>

      {/* Conversation settings */}
      <SettingSection title="Conversation settings">
        <SettingRow
          title="Conversation history"
          description="Turn on conversation history to show the current message and all previous messages in a conversation."
          control={
            <ToggleSwitch
              enabled={!!config.includeConversationHistory}
              label="Include conversation history in replies"
              saving={savingKey === "includeConversationHistory"}
              onChange={(v) => saveSetting("includeConversationHistory", v)}
            />
          }
        />

        <SettingRow
          title="Reply to the sender only"
          description="When this is on, replying to an email pre-fills only the person who wrote in. Anyone else who was on the original To or CC line is left off the reply, so teammates don't accidentally reply to everyone on the thread. Recipients can still be added back manually."
          control={
            <ToggleSwitch
              enabled={!!config.replyToSenderOnly}
              label="Only pre-fill the original sender"
              saving={savingKey === "replyToSenderOnly"}
              onChange={(v) => saveSetting("replyToSenderOnly", v)}
            />
          }
        />

        <SettingRow
          title="Convert all inbound emails to tickets"
          description="Automatically convert emails to tickets for streamlined issue handling. Automatically created tickets won't have attributes filled in, even if they're required."
          control={
            <div className="flex flex-col items-start md:items-end gap-3">
              <ToggleSwitch
                enabled={!!config.convertToTickets}
                label="Convert inbound emails to tickets"
                saving={savingKey === "convertToTickets"}
                onChange={(v) => saveSetting("convertToTickets", v)}
              />
              {config.convertToTickets && (
                <DefaultTicketTypePicker
                  types={ticketTypes}
                  value={config.defaultTicketType}
                  saving={savingKey === "defaultTicketType"}
                  onChange={(id) => saveSetting("defaultTicketType", id)}
                />
              )}
            </div>
          }
        />

        <SettingRow
          title="Detect customers in forwarded emails"
          description={`When a teammate manually forwards an email to your workspace address (dwjh59ys@qqq-${tenantId.substring(0, 8)}.intercom-mail.com), automatically detect the customer's email address and add it to the conversation.`}
          control={
            <ToggleSwitch
              enabled={!!config.detectForwardedCustomers}
              label="Enable auto-detection of customer emails"
              saving={savingKey === "detectForwardedCustomers"}
              onChange={(v) => saveSetting("detectForwardedCustomers", v)}
            />
          }
        />

        <SettingRow
          title="Split conversations on subject change"
          description="When enabled, emails with a different subject line will create a new conversation instead of threading into the existing one."
          control={
            <ToggleSwitch
              enabled={!!config.splitOnSubjectChange}
              label="Create new conversations when email subject changes"
              saving={savingKey === "splitOnSubjectChange"}
              onChange={(v) => saveSetting("splitOnSubjectChange", v)}
            />
          }
        />

        <SettingRow
          title="Ignored addresses"
          description="Prevent your email addresses from being incorrectly added to conversations as users."
          control={<LinkAction label="Configure ignored addresses" onClick={() => alert("Configure ignored addresses")} />}
        />

        <SettingRow
          title="Trusted senders"
          description="Emails from these addresses or domains will not be marked as spam."
          control={<LinkAction label="Configure trusted senders" onClick={() => alert("Configure trusted senders")} />}
        />
      </SettingSection>

      {/* Signatures */}
      <SettingSection title="Signatures">
        <SettingRow
          title="Email signatures"
          description="Customize the email signature for your business. This signature will be applied to all support emails written by your team inbox, including replies. Learn more."
          control={<LinkAction label="Customize default signature" onClick={() => alert("Customize signature")} />}
        />
      </SettingSection>

      {/* Notifications */}
      <SettingSection title="Notifications">
        <SettingRow
          title="Deliverability notifications"
          description="Control which teammates are notified about email deliverability issues."
          control={<LinkAction label="Configure deliverability notifications" onClick={() => alert("Deliverability notifications")} />}
        />

        <SettingRow
          title="Email notifications"
          description="Control when you want to send updates to your customers when they go offline."
          control={
            <div className="flex flex-col gap-3 items-start md:items-end">
              <ToggleSwitch
                enabled={config.emailNotifConversationUpdates !== false}
                label="Conversation updates"
                sublabel="Share conversation updates by email when customers go offline."
                saving={savingKey === "emailNotifConversationUpdates"}
                onChange={(v) => saveSetting("emailNotifConversationUpdates", v)}
              />
              <ToggleSwitch
                enabled={config.emailNotifTicketUpdates !== false}
                label="Ticket updates"
                sublabel="Share status updates for shared tickets by email."
                saving={savingKey === "emailNotifTicketUpdates"}
                onChange={(v) => saveSetting("emailNotifTicketUpdates", v)}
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
          control={
            <div className="flex flex-col gap-3 text-xs text-[#D0D1D6]">
              <label className="flex items-start gap-2.5 cursor-pointer">
                <input
                  type="radio"
                  name="fileHosting"
                  checked={(config.fileHostingMode ?? "HOSTED") === "HOSTED"}
                  onChange={() => saveSetting("fileHostingMode", "HOSTED")}
                  className="mt-0.5 accent-[#F48A5B]"
                />
                <div>
                  <span className="font-bold text-white">Hosted (recommended)</span>
                  <p className="text-[12px] text-[#A1A3AF] leading-tight mt-0.5">
                    Files are hosted by Intercom and sent as links. There&apos;s no size limit.
                  </p>
                </div>
              </label>

              <label className="flex items-start gap-2.5 cursor-pointer">
                <input
                  type="radio"
                  name="fileHosting"
                  checked={config.fileHostingMode === "ATTACHED"}
                  onChange={() => saveSetting("fileHostingMode", "ATTACHED")}
                  className="mt-0.5 accent-[#F48A5B]"
                />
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

      {/* Configure Auto Reply Drawer */}
      <AutoReplyDrawer
        open={showAutoReplyModal}
        onClose={() => setShowAutoReplyModal(false)}
        tenantId={tenantId}
        autoReplyEnabled={autoReplyEnabled}
      />
    </div>
  );
}

/**
 * Loại ticket cho email tự thành ticket. Lưu id loại ticket (giá trị cũ dạng chữ như "Tickets"
 * không khớp loại nào nên được coi như chưa chọn).
 */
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
        Chưa có loại ticket nào đang bật, email sẽ chưa tự thành ticket.{" "}
        <Link href="/dashboard/settings?tab=tickets" className="text-sky-400 underline">
          Tạo loại ticket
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
          {!selected && <option value="">Chọn loại ticket</option>}
          {types.map((type) => (
            <option key={type.id} value={type.id}>
              {`${type.icon || "🎟️"} ${type.name}`}
            </option>
          ))}
        </select>
      </div>
      {!selected && (
        <span className="text-xs text-amber-300">Chưa chọn loại ticket (hoặc loại cũ đã bị tắt/xoá), email sẽ chưa tự thành ticket.</span>
      )}
    </div>
  );
}
