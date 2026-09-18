"use client";

import { useState, useEffect, useCallback } from "react";
import { X, Loader2, Trash2 } from "lucide-react";
import { emailTemplateService, EmailTemplate } from "@/services/email-template.service";
import type { AutoReplyTriggerContext } from "@/services/email-template.service";
import { conversationService, TeamInboxDetail } from "@/services/conversation.service";
import { channelService, EmailChannelResponse } from "@/services/channel.service";
import { toast } from "@/components/ui/toast";

import type { HolidayCondition, HolidayConditions, RuleFormPanelProps } from "./types";
import { DEFAULT_TIMEZONE, SCOPE_OPTIONS, TRIGGER_OPTIONS, POLICY_OPTIONS } from "./constants";
import { RadioCard } from "./RadioCard";
import { TemplateSelect } from "./TemplateSelect";
import { InboxSelect } from "./InboxSelect";
import { ChannelSelect } from "./ChannelSelect";
import { useAuthStore } from "@/stores/auth-store";

function SectionLabel({ children }: { children: React.ReactNode }) {
  return (
    <p className="text-[10px] font-bold uppercase tracking-[0.12em] text-[#5A5D72] mb-2">
      {children}
    </p>
  );
}

function Divider() {
  return <div className="border-t border-[#212430] my-5" />;
}

export function RuleFormPanel({
  selectedRule,
  form,
  saving,
  onFormChange,
  onSave,
  onClose,
  onDelete,
  tenantId,
}: RuleFormPanelProps) {
  const [templates, setTemplates] = useState<EmailTemplate[]>([]);
  const [loadingTemplates, setLoadingTemplates] = useState(false);

  const [inboxes, setInboxes] = useState<TeamInboxDetail[]>([]);
  const [loadingInboxes, setLoadingInboxes] = useState(false);

  const [channels, setChannels] = useState<EmailChannelResponse[]>([]);
  const [loadingChannels, setLoadingChannels] = useState(false);

  const isEditMode = !!selectedRule;
  const holidayConditions = form.conditions as HolidayConditions;
  const holidays = (holidayConditions.holidays ?? []).map((holiday) => {
    const legacyDate = holiday.date ?? "";
    const startDate = holiday.startDate || legacyDate;
    return {
      ...holiday,
      startDate,
      endDate: holiday.endDate || startDate,
    };
  });
  const user = useAuthStore((state) => state.user)

  const updateHolidayConditions = (patch: Partial<HolidayConditions>) => {
    onFormChange({
      conditions: {
        ...form.conditions,
        ...patch,
      },
    });
  };

  const updateHoliday = (
    index: number,
    patch: Partial<HolidayCondition>
  ) => {
    const next = holidays.map((holiday, currentIndex) =>
      currentIndex === index ? { ...holiday, ...patch } : holiday
    );
    updateHolidayConditions({ holidays: next });
  };

  const addHoliday = () => {
    updateHolidayConditions({
      timezone: holidayConditions.timezone || DEFAULT_TIMEZONE,
      holidays: [...holidays, { startDate: "", endDate: "", name: "" }],
    });
  };

  const removeHoliday = (index: number) => {
    updateHolidayConditions({
      holidays: holidays.filter((_, currentIndex) => currentIndex !== index),
    });
  };

  // triggerType của rule tương ứng triggerContext khi gọi API
  const ruleTriggerContext = (form.triggerType ?? null) as AutoReplyTriggerContext | null;

  const loadTemplates = useCallback(async () => {
    if (!tenantId) return;
    try {
      setLoadingTemplates(true);
      const items = await emailTemplateService.forRule({
        tenantId,
        triggerContext: ruleTriggerContext,
      });
      setTemplates(items);
    } catch {
      toast.error("Failed to load templates.");
    } finally {
      setLoadingTemplates(false);
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tenantId, form.triggerType]);

  const loadInboxes = useCallback(async () => {
    if (!tenantId) return;
    try {
      setLoadingInboxes(true);
      const raw = await conversationService.getDetailedInboxesByTenant(tenantId);
      const list = Array.isArray(raw)
        ? raw
        : Array.isArray((raw as any)?.data)
          ? (raw as any).data
          : [];
      setInboxes(list);
    } catch {
    } finally {
      setLoadingInboxes(false);
    }
  }, [tenantId]);

  const loadChannels = useCallback(async () => {
    if (!tenantId) return;
    try {
      setLoadingChannels(true);
      const raw = await channelService.getEmailChannelsActiveByTenant(tenantId);
      const list = Array.isArray(raw)
        ? raw
        : Array.isArray((raw as any)?.data)
          ? (raw as any).data
          : [];
      setChannels(list);
    } catch {
    } finally {
      setLoadingChannels(false);
    }
  }, [tenantId]);

  useEffect(() => {
    loadTemplates();
    loadInboxes();
    loadChannels();
  }, [loadTemplates, loadInboxes, loadChannels]);

  return (
    <div className="flex-1 flex flex-col h-full bg-[#0f111a] overflow-hidden">
      {/* ── Sticky header ───────────────────────────────────────── */}
      <div className="flex h-14 shrink-0 items-center justify-between border-b border-white/6 px-6 bg-[#0f111a]">
        <div>
          <p className="text-[14px] font-semibold text-white leading-none">
            {isEditMode ? "Edit Auto Reply Rule" : "Create Auto Reply Rule"}
          </p>
          {/* <p className="text-[11px] text-[#555870] leading-none mt-1">
            {isEditMode ? `ID: ${selectedRule.id}` : "Configure trigger, scope & policy"}
          </p> */}
        </div>

        {/* <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={onClose}
            disabled={saving}
            className="rounded-xl border border-white/10 bg-white/5 px-3.5 py-1.5 text-[13px] font-medium text-[#9DA0B3] hover:bg-white/10 hover:text-white transition disabled:opacity-40"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={onSave}
            disabled={saving}
            className="flex items-center gap-1.5 rounded-xl bg-[#F48A5B] px-4 py-1.5 text-[13px] font-semibold text-white hover:bg-[#F07A48] active:bg-[#E06838] transition disabled:opacity-50 disabled:cursor-not-allowed shadow-[0_0_16px_rgba(244,138,91,0.3)]"
          >
            {saving ? (
              <>
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
                Saving…
              </>
            ) : isEditMode ? (
              "Update Rule"
            ) : (
              "Save Rule"
            )}
          </button>
          <button
            type="button"
            onClick={onClose}
            className="ml-1 rounded-lg p-1.5 text-[#5A5D72] hover:text-white hover:bg-white/5 transition"
          >
            <X className="w-4 h-4" />
          </button>
        </div> */}
      </div>

      {/* ── Scrollable Body ─────────────────────────────────────── */}
      <div className="flex-1 overflow-y-auto px-6 py-6 space-y-5">
        {/* 1. Enable Toggle */}
        <div className="flex items-center justify-between rounded-xl border border-[#2E3140] bg-[#141621] px-4 py-3.5">
          <div>
            <p className="text-[13px] font-semibold text-white">Enable Rule</p>
            <p className="text-[11px] text-[#7A7D8E] mt-0.5">
              Automatically send reply emails when conditions match
            </p>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={form.enabled}
            onClick={() => onFormChange({ enabled: !form.enabled })}
            className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out ${form.enabled
              ? "bg-[#F48A5B] shadow-[0_0_10px_rgba(244,138,91,0.4)]"
              : "bg-[#2E3140]"
              }`}
          >
            <span
              className={`pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow transform transition duration-200 ease-in-out ${form.enabled ? "translate-x-4" : "translate-x-0"
                }`}
            />
          </button>
        </div>

        <Divider />

        {/* 2. Rule Name */}
        <div>
          <SectionLabel>Rule Name</SectionLabel>
          <input
            type="text"
            value={form.name}
            onChange={(e) => onFormChange({ name: e.target.value })}
            placeholder="e.g. Default Out of Office Reply"
            className="w-full rounded-xl border border-[#2E3140] bg-[#1A1D28] px-3.5 py-2.5 text-[13px] text-white placeholder-[#3E4255] outline-none transition focus:border-[#F48A5B]/40 focus:ring-1 focus:ring-[#F48A5B]/20"
          />
        </div>

        <Divider />

        {/* 3. Scope */}
        <div>
          <SectionLabel>Scope</SectionLabel>
          <div className="space-y-2">
            {SCOPE_OPTIONS.map((opt) => (
              <RadioCard
                key={opt.value}
                option={opt}
                selected={form.scopeType}
                onSelect={(v) =>
                  onFormChange({ scopeType: v, inboxId: "", channelId: "" })
                }
              />
            ))}
          </div>

          {form.scopeType === "INBOX" && (
            <InboxSelect
              inboxes={inboxes}
              loading={loadingInboxes}
              value={form.inboxId}
              onChange={(id) => onFormChange({ inboxId: id })}
            />
          )}

          {form.scopeType === "CHANNEL" && (
            <ChannelSelect
              channels={channels}
              loading={loadingChannels}
              value={form.channelId}
              onChange={(id) => onFormChange({ channelId: id })}
            />
          )}
        </div>

        <Divider />

        {/* 4. Trigger */}
        <div>
          <SectionLabel>Trigger Condition</SectionLabel>
          <div className="space-y-2">
            {TRIGGER_OPTIONS.map((opt) => (
              <RadioCard
                key={opt.value}
                option={opt}
                selected={form.triggerType}
                onSelect={(v) =>
                  onFormChange({
                    triggerType: v,
                    conditions:
                      v === "HOLIDAY"
                        ? {
                          ...form.conditions,
                          timezone:
                            (form.conditions as HolidayConditions).timezone ||
                            DEFAULT_TIMEZONE,
                          holidays:
                            (form.conditions as HolidayConditions).holidays ?? [],
                        }
                        : form.conditions,
                  })
                }
              />
            ))}
          </div>

          {form.triggerType === "HOLIDAY" && (
            <div className="mt-3 rounded-xl border border-[#2E3140] bg-[#141621] p-4 space-y-3">
              <div>
                <label className="block text-[11px] font-semibold text-[#9DA0B3] mb-1.5">
                  Holiday timezone
                </label>
                <input
                  type="text"
                  value={user?.timezone || holidayConditions.timezone}
                  onChange={(e) =>
                    updateHolidayConditions({ timezone: e.target.value })
                  }
                  disabled
                  placeholder="Asia/Bangkok"
                  className="w-full rounded-lg border border-[#2E3140] bg-[#1A1D28] px-3 py-2 text-[12px] text-white placeholder-[#3E4255] outline-none transition focus:border-[#F48A5B]/40"
                />
                <p className="mt-1.5 text-[10px] text-[#555870]">
                  Timezone is inherited from workspace settings. Backend will use the workspace timezone when saving this rule.
                </p>
                {/* <p className="mt-1.5 text-[10px] text-[#555870]">
                  Dates are saved as local calendar dates in this timezone, not converted to UTC.
                </p> */}
              </div>

              <div className="space-y-2">
                <div className="flex items-center justify-between">
                  <p className="text-[11px] font-semibold text-[#9DA0B3]">
                    Holiday dates
                  </p>
                  <button
                    type="button"
                    onClick={addHoliday}
                    className="rounded-lg border border-[#F48A5B]/30 px-2.5 py-1 text-[11px] font-semibold text-[#F48A5B] hover:bg-[#F48A5B]/10 transition"
                  >
                    + Add period
                  </button>
                </div>

                {holidays.length === 0 ? (
                  <div className="rounded-lg border border-dashed border-white/10 px-3 py-3 text-[11px] text-[#6F7285]">
                    No holiday periods yet. Add at least one date range before saving.
                  </div>
                ) : (
                  holidays.map((holiday, index) => (
                    <div
                      key={`${holiday.startDate}-${holiday.endDate}-${index}`}
                      className="grid grid-cols-[140px_140px_1fr_auto] gap-2"
                    >
                      <input
                        type="date"
                        value={holiday.startDate}
                        onChange={(e) =>
                          updateHoliday(index, {
                            startDate: e.target.value,
                            endDate: holiday.endDate || e.target.value,
                          })
                        }
                        title="Start date"
                        className="rounded-lg border border-[#2E3140] bg-[#1A1D28] px-2.5 py-2 text-[12px] text-white outline-none transition focus:border-[#F48A5B]/40 [&::-webkit-calendar-picker-indicator]:cursor-pointer [&::-webkit-calendar-picker-indicator]:brightness-200 [&::-webkit-calendar-picker-indicator]:invert [&::-webkit-calendar-picker-indicator]:opacity-80"
                      />
                      <input
                        type="date"
                        min={holiday.startDate || undefined}
                        value={holiday.endDate}
                        onChange={(e) =>
                          updateHoliday(index, { endDate: e.target.value })
                        }
                        title="End date"
                        className="rounded-lg border border-[#2E3140] bg-[#1A1D28] px-2.5 py-2 text-[12px] text-white outline-none transition focus:border-[#F48A5B]/40 [&::-webkit-calendar-picker-indicator]:cursor-pointer [&::-webkit-calendar-picker-indicator]:brightness-200 [&::-webkit-calendar-picker-indicator]:invert [&::-webkit-calendar-picker-indicator]:opacity-80"
                      />
                      <input
                        type="text"
                        value={holiday.name}
                        onChange={(e) =>
                          updateHoliday(index, { name: e.target.value })
                        }
                        placeholder="Holiday name"
                        className="rounded-lg border border-[#2E3140] bg-[#1A1D28] px-2.5 py-2 text-[12px] text-white placeholder-[#3E4255] outline-none transition focus:border-[#F48A5B]/40"
                      />
                      <button
                        type="button"
                        onClick={() => removeHoliday(index)}
                        className="rounded-lg border border-red-500/20 px-2.5 py-2 text-[11px] text-red-300 hover:bg-red-500/10 transition"
                      >
                        Remove
                      </button>
                    </div>
                  ))
                )}
              </div>
            </div>
          )}
        </div>

        <Divider />

        {/* 5. Template */}
        <div>
          <SectionLabel>Response Template</SectionLabel>
          {form.triggerType && (
            <p className="mb-2 text-[10px] text-[#7A7D8E] leading-relaxed">
              Showing templates for <span className="text-[#F48A5B] font-semibold">{form.triggerType.replace(/_/g, " ")}</span> trigger (exact match + General).
            </p>
          )}
          <TemplateSelect
            templates={templates}
            loading={loadingTemplates}
            value={form.templateId}
            onChange={(id) => onFormChange({ templateId: id })}
          />
          {templates.length === 0 && !loadingTemplates && (
            <p className="mt-2 text-[11px] text-[#F48A5B]/80 leading-relaxed">
              No matching AUTO_REPLY templates found. Create one with Trigger Context = <strong>{form.triggerType?.replace(/_/g, " ") ?? "AUTO_REPLY"}</strong> or General.
            </p>
          )}
        </div>

        <Divider />

        {/* 6. Send Policy */}
        <div>
          <SectionLabel>Send Policy</SectionLabel>
          <div className="space-y-2">
            {POLICY_OPTIONS.map((opt) => (
              <RadioCard
                key={opt.value}
                option={opt}
                selected={form.sendPolicy}
                onSelect={(v) => onFormChange({ sendPolicy: v })}
              />
            ))}
          </div>

          {form.sendPolicy === "COOLDOWN" && (
            <div className="mt-3 flex items-center gap-3 rounded-xl border border-[#2E3140] bg-[#141621] px-4 py-3">
              <label
                htmlFor="auto-reply-cooldown"
                className="text-[12px] text-[#9DA0B3] whitespace-nowrap"
              >
                Cooldown duration
              </label>
              <input
                id="auto-reply-cooldown"
                type="number"
                min={1}
                max={10080}
                value={form.cooldownMinutes}
                onChange={(e) =>
                  onFormChange({
                    cooldownMinutes: Math.max(1, Number(e.target.value)),
                  })
                }
                className="w-20 rounded-lg border border-[#2E3140] bg-[#1A1D28] px-2.5 py-1.5 text-center text-[13px] text-white outline-none transition focus:border-[#F48A5B]/40"
              />
              <span className="text-[12px] text-[#555870]">minutes</span>
            </div>
          )}
        </div>

        <Divider />

        {/* 7. Priority */}
        <div>
          <SectionLabel>Priority Level</SectionLabel>
          <div className="flex items-center gap-3 rounded-xl border border-[#2E3140] bg-[#141621] px-4 py-3">
            <label
              htmlFor="auto-reply-priority"
              className="text-[12px] text-[#9DA0B3] flex-1"
            >
              Priority Value
              <span className="ml-1 text-[#555870]">(1 = highest priority)</span>
            </label>
            <input
              id="auto-reply-priority"
              type="number"
              min={1}
              max={1000}
              step={10}
              value={form.priority}
              onChange={(e) =>
                onFormChange({
                  priority: Math.min(
                    1000,
                    Math.max(1, Number(e.target.value))
                  ),
                })
              }
              className="w-20 rounded-lg border border-[#2E3140] bg-[#1A1D28] px-2.5 py-1.5 text-center text-[13px] font-semibold text-white outline-none transition focus:border-[#F48A5B]/40"
            />
          </div>
          <p className="mt-2 text-[11px] text-[#555870] leading-relaxed">
            Rules are evaluated in order of priority value.
          </p>
        </div>

        {/* Bottom spacer */}
        <div className="h-6" />
      </div>

      {/* ── Sticky footer ───────────────────────────────────────── */}
      <div className="shrink-0 border-t border-white/6 bg-[#0f111a] px-6 py-3.5 flex items-center justify-between">
        {isEditMode && onDelete ? (
          <button
            type="button"
            onClick={() => onDelete(selectedRule)}
            className="flex items-center gap-1.5 text-[12px] text-red-400 hover:text-red-300 font-medium transition"
          >
            <Trash2 className="w-3.5 h-3.5" />
            Delete Rule
          </button>
        ) : (
          <span className="text-[11px] text-[#555870]">New rule mode</span>
        )}

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={onClose}
            disabled={saving}
            className="rounded-xl border border-white/10 bg-white/5 px-3.5 py-1.5 text-[12px] font-medium text-[#9DA0B3] hover:bg-white/10 transition"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={onSave}
            disabled={saving}
            className="flex items-center gap-1.5 rounded-xl bg-[#F48A5B] px-4 py-1.5 text-[12px] font-semibold text-white hover:bg-[#F07A48] transition"
          >
            {saving ? "Saving..." : isEditMode ? "Update" : "Save"}
          </button>
        </div>
      </div>
    </div>
  );
}
