"use client";

import { useState, useEffect, useCallback } from "react";
import { PlusOutlined, ThunderboltOutlined } from "@ant-design/icons";
import {
  emailAutoReplyService,
  EmailAutoReplyRule,
  EmailAutoReplyRulePayload,
} from "@/services/email-auto-reply.service";
import { toast } from "@/components/ui/toast";

import type {
  FormState,
  AutoReplyDrawerProps,
  ActiveRuleStatusFilter,
  HolidayConditions,
} from "./types";
import { DEFAULT_FORM } from "./constants";
import { RuleListPanel } from "./RuleListPanel";
import { RuleFormPanel } from "./RuleFormPanel";
import { RuleDeleteConfirmModal } from "./RuleDeleteConfirmModal";
import { useWorkspaceSchedulingTimezone } from "@/hooks/use-workspace-settings";
import { businessScheduleTimeZone, isSupportedTimeZone } from "@/utils/workspace-time";

export function AutoReplyDrawer({
  open,
  onClose,
  tenantId,
  autoReplyEnabled = false,
  inline = false,
}: AutoReplyDrawerProps) {
  const tenantTimezone = useWorkspaceSchedulingTimezone();
  const [rules, setRules] = useState<EmailAutoReplyRule[]>([]);
  const [loadingRules, setLoadingRules] = useState(false);
  const [loadingMoreRules, setLoadingMoreRules] = useState(false);
  const [rulePage, setRulePage] = useState({
    totalItems: 0,
    page: 0,
    size: 20,
    totalPages: 0,
    hasNext: false,
    hasPrevious: false,
  });

  const [search, setSearch] = useState("");
  const [activeStatus, setActiveStatus] =
    useState<ActiveRuleStatusFilter>("ALL");

  const [selectedRule, setSelectedRule] = useState<EmailAutoReplyRule | null>(
    null,
  );
  const [showForm, setShowForm] = useState(false);
  const [form, setForm] = useState<FormState>(DEFAULT_FORM);

  const [saving, setSaving] = useState(false);
  const [togglingId, setTogglingId] = useState<string | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<EmailAutoReplyRule | null>(
    null,
  );

  const loadRules = useCallback(
    async (page = 0) => {
      if (!tenantId) return;
      const isLoadMore = page > 0;
      try {
        if (isLoadMore) {
          setLoadingMoreRules(true);
        } else {
          setLoadingRules(true);
        }
        const enabled =
          activeStatus === "ENABLED"
            ? true
            : activeStatus === "DISABLED"
              ? false
              : "";
        const data = await emailAutoReplyService.list({
          tenantId,
          search,
          enabled,
          page,
          size: 10,
        });
        setRules((prev) => {
          const nextItems = data.items ?? [];
          if (!isLoadMore) return nextItems;

          const merged = new Map(prev.map((rule) => [rule.id, rule]));
          nextItems.forEach((rule) => merged.set(rule.id, rule));
          return Array.from(merged.values());
        });
        setRulePage({
          totalItems: data.totalItems ?? 0,
          page: data.page ?? page,
          size: data.size ?? rulePage.size,
          totalPages: data.totalPages ?? 0,
          hasNext: Boolean(data.hasNext),
          hasPrevious: Boolean(data.hasPrevious),
        });
      } catch {
        toast.error("Failed to load auto reply rules.");
      } finally {
        if (isLoadMore) {
          setLoadingMoreRules(false);
        } else {
          setLoadingRules(false);
        }
      }
    },
    [activeStatus, rulePage.size, search, tenantId],
  );

  const handleLoadMoreRules = useCallback(() => {
    if (loadingRules || loadingMoreRules || !rulePage.hasNext) return;
    loadRules(rulePage.page + 1);
  }, [
    loadRules,
    loadingMoreRules,
    loadingRules,
    rulePage.hasNext,
    rulePage.page,
  ]);

  useEffect(() => {
    if (open) {
      const timeoutId = window.setTimeout(() => {
        loadRules(0);
      }, 250);

      return () => window.clearTimeout(timeoutId);
    }
  }, [open, loadRules]);

  useEffect(() => {
    if (inline) return;
    if (open) document.body.style.overflow = "hidden";
    else document.body.style.overflow = "";
    return () => {
      document.body.style.overflow = "";
    };
  }, [open, inline]);

  const handleCreate = () => {
    setSelectedRule(null);
    setForm({
      ...DEFAULT_FORM,
      conditions: {
        ...DEFAULT_FORM.conditions,
        timezone: tenantTimezone ?? undefined,
        holidays: [],
      },
    });
    setShowForm(true);
  };

  const handleEdit = (rule: EmailAutoReplyRule) => {
    setSelectedRule(rule);
    setForm({
      name: rule.name,
      enabled: rule.enabled,
      scopeType: rule.scopeType,
      inboxId: rule.inboxId ?? "",
      channelId: rule.channelId ?? "",
      triggerType: rule.triggerType,
      templateId: rule.templateId,
      sendPolicy: rule.sendPolicy,
      cooldownMinutes: rule.cooldownMinutes ?? 30,
      priority: rule.priority,
      conditions: {
        ...DEFAULT_FORM.conditions,
        ...(rule.conditions ?? {}),
        // Rules without a stored zone already run on UTC on the server.
        timezone: businessScheduleTimeZone(
          rule.triggerType === "HOLIDAY" ? rule.conditions?.timezone : null,
          rule.triggerType === "HOLIDAY",
          tenantTimezone,
        ) ?? undefined,
      },
    });
    setShowForm(true);
  };

  const handleToggle = async (rule: EmailAutoReplyRule) => {
    try {
      setTogglingId(rule.id);
      const updated = await emailAutoReplyService.toggle(
        rule.id,
        tenantId,
        !rule.enabled,
      );
      setRules((prev) => prev.map((r) => (r.id === updated.id ? updated : r)));
      if (selectedRule?.id === updated.id) {
        setSelectedRule(updated);
        setForm((f) => ({ ...f, enabled: updated.enabled }));
      }
      await loadRules(0);
      toast.success(updated.enabled ? "Rule enabled." : "Rule disabled.");
    } catch {
      toast.error("Failed to toggle rule.");
    } finally {
      setTogglingId(null);
    }
  };

  const handleSave = async () => {
    if (!form.name.trim()) {
      toast.error("Rule name is required.");
      return;
    }
    if (!form.templateId) {
      toast.error("Please select a response template.");
      return;
    }
    if (form.scopeType === "INBOX" && !form.inboxId) {
      toast.error("Please select an inbox.");
      return;
    }
    if (form.scopeType === "CHANNEL" && !form.channelId) {
      toast.error("Please select a channel.");
      return;
    }
    const holidayTimezone = (form.conditions as HolidayConditions).timezone || tenantTimezone;
    if (form.triggerType === "HOLIDAY") {
      const conditions = form.conditions as HolidayConditions;
      const holidays = conditions.holidays ?? [];
      const validHolidays = holidays.filter((holiday) => {
        const startDate = holiday.startDate || holiday.date || "";
        const endDate = holiday.endDate || startDate;
        return startDate && endDate && endDate >= startDate;
      });
      const hasInvalidRange = holidays.some((holiday) => {
        const startDate = holiday.startDate || holiday.date || "";
        const endDate = holiday.endDate || startDate;
        return Boolean(startDate && endDate && endDate < startDate);
      });

      if (!isSupportedTimeZone(holidayTimezone)) {
        toast.error("A valid time zone is required for holiday rules. Check General Settings.");
        return;
      }
      if (validHolidays.length === 0) {
        toast.error("Please add at least one valid holiday date range.");
        return;
      }
      if (hasInvalidRange) {
        toast.error(
          "Holiday end date must be the same as or after start date.",
        );
        return;
      }
    }

    const normalizedConditions =
      form.triggerType === "HOLIDAY"
        ? {
            ...form.conditions,
            timezone: holidayTimezone,
            holidays: ((form.conditions as HolidayConditions).holidays ?? [])
              .map((holiday) => ({
                startDate: holiday.startDate || holiday.date || "",
                endDate:
                  holiday.endDate || holiday.startDate || holiday.date || "",
                name: holiday.name.trim(),
              }))
              .filter(
                (holiday) =>
                  holiday.startDate &&
                  holiday.endDate &&
                  holiday.endDate >= holiday.startDate,
              ),
          }
        : form.conditions;

    const payload: EmailAutoReplyRulePayload = {
      tenantId,
      name: form.name.trim(),
      enabled: form.enabled,
      priority: form.priority,
      scopeType: form.scopeType,
      inboxId:
        form.scopeType === "INBOX" ? form.inboxId || undefined : undefined,
      channelId:
        form.scopeType === "CHANNEL" ? form.channelId || undefined : undefined,
      triggerType: form.triggerType,
      templateId: form.templateId,
      sendPolicy: form.sendPolicy,
      cooldownMinutes:
        form.sendPolicy === "COOLDOWN" ? form.cooldownMinutes : undefined,
      conditions: normalizedConditions,
    };

    try {
      setSaving(true);
      if (selectedRule) {
        await emailAutoReplyService.update(selectedRule.id, payload);
        toast.success("Rule updated successfully.");
      } else {
        await emailAutoReplyService.create(payload);
        toast.success("Rule created successfully.");
      }
      await loadRules(0);
      setShowForm(false);
      setSelectedRule(null);
    } catch {
      toast.error("Failed to save auto reply rule.");
    } finally {
      setSaving(false);
    }
  };

  const handleDeleteConfirm = async () => {
    if (!deleteTarget) return;
    try {
      await emailAutoReplyService.delete(deleteTarget.id, tenantId);
      await loadRules(0);
      if (selectedRule?.id === deleteTarget.id) {
        setShowForm(false);
        setSelectedRule(null);
      }
      toast.success("Rule deleted successfully.");
    } catch {
      toast.error("Failed to delete rule.");
    } finally {
      setDeleteTarget(null);
    }
  };

  if (!open) return null;

  const isSplitView = !inline || showForm;

  const content = (
    <>
      {/* Left Panel: Rule List (full-width in inline browse mode, sidebar when editing) */}
      <RuleListPanel
        rules={rules}
        loading={loadingRules}
        loadingMore={loadingMoreRules}
        search={search}
        filtered={rules}
        activeStatus={activeStatus}
        totalItems={rulePage.totalItems}
        hasNext={rulePage.hasNext}
        selectedId={selectedRule?.id}
        compact={isSplitView}
        togglingId={togglingId}
        onSearchChange={setSearch}
        onStatusChange={setActiveStatus}
        onLoadMore={handleLoadMoreRules}
        onEdit={handleEdit}
        onToggle={handleToggle}
        onDelete={(r) => setDeleteTarget(r)}
        onCreate={handleCreate}
      />

      {/* Right Panel: Rule Form (shown only when editing/creating in inline mode, or always in drawer mode) */}
      {showForm ? (
        <div className="flex-1 flex flex-col min-w-0 h-full overflow-hidden">
          {!autoReplyEnabled && (
            <div className="mx-6 mt-5 rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-3 text-xs text-amber-100">
              Auto replies are disabled for this workspace. Rules are saved but
              will not run until auto replies are enabled in Email settings.
            </div>
          )}
          <RuleFormPanel
            selectedRule={selectedRule}
            form={{ ...form, conditions: {
              ...form.conditions,
              timezone: (form.conditions as HolidayConditions).timezone || tenantTimezone || undefined,
            } }}
            saving={saving}
            onFormChange={(patch) => setForm((f) => ({ ...f, ...patch }))}
            onSave={handleSave}
            onClose={() => setShowForm(false)}
            onDelete={(r) => setDeleteTarget(r)}
            tenantId={tenantId}
          />
        </div>
      ) : !inline ? (
        <div className="flex-1 flex flex-col items-center justify-center p-8 text-center bg-[#0f111a]">
          {!autoReplyEnabled && (
            <div className="mb-5 rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-3 text-xs text-amber-100 max-w-md">
              Auto replies are disabled for this workspace. Rules are saved but
              will not run until auto replies are enabled in Email settings.
            </div>
          )}
          <div className="w-11 h-11 rounded-xl bg-orange-500/10 border border-orange-500/20 flex items-center justify-center mb-3 text-orange-400">
            <ThunderboltOutlined className="text-[18px]" />
          </div>
          <h3 className="text-sm font-semibold text-white mb-1">
            Auto-reply Rules
          </h3>
          <p className="text-xs text-slate-400 max-w-md leading-relaxed mb-5">
            Select a rule from the list on the left to edit its scope, trigger,
            and template, or create a new auto-reply rule for your inbox.
          </p>
          <button
            type="button"
            onClick={handleCreate}
            className="inline-flex items-center gap-1.5 rounded-xl bg-[#F48A5B] px-4 py-2 text-xs font-semibold text-white hover:bg-[#f37b44] transition shadow-sm active:scale-95 cursor-pointer"
          >
            <PlusOutlined className="text-[12px]" />
            <span>Create New Rule</span>
          </button>
        </div>
      ) : null}
    </>
  );

  return (
    <>
      {inline ? (
        <div className="space-y-4">
          {!autoReplyEnabled && !showForm && (
            <div className="rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-3 text-xs text-amber-100">
              Auto replies are disabled for this workspace. Rules are saved but
              will not run until auto replies are enabled in Email settings.
            </div>
          )}
          <div
            className={`flex rounded-2xl border border-slate-800/80 bg-[#14151b] overflow-hidden ${
              showForm ? "h-[680px] max-h-[78vh]" : ""
            }`}
          >
            {content}
          </div>
        </div>
      ) : (
        <>
          {/* Backdrop */}
          <div
            className="fixed inset-0 z-[100] bg-black/60 backdrop-blur-sm"
            onClick={onClose}
          />

          {/* Main Slide-Over Drawer */}
          <div
            className="fixed inset-y-0 right-0 z-[110] w-full max-w-5xl flex bg-[#0f111a] shadow-2xl border-l border-white/6"
            style={{
              boxShadow: "-20px 0 80px rgba(0,0,0,0.8)",
            }}
          >
            {content}
          </div>
        </>
      )}

      {/* Delete Confirmation Modal */}
      {deleteTarget && (
        <RuleDeleteConfirmModal
          ruleName={deleteTarget.name}
          onConfirm={handleDeleteConfirm}
          onCancel={() => setDeleteTarget(null)}
        />
      )}
    </>
  );
}

// Backward-compatibility export alias
export { AutoReplyDrawer as ConfigureAutoReplyModal };
