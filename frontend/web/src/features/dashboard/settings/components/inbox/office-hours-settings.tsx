"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { PlusOutlined } from "@ant-design/icons";
import { SettingsIcon } from "../ui/settings-icon";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useWorkspaceSchedulingTimezone } from "@/hooks/use-workspace-settings";
import { businessScheduleTimeZone } from "@/utils/workspace-time";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { conversationService, type TeamInboxDetail } from "@/services/conversation.service";
import { OfficeHoursConfig, OfficeHoursSettingCard } from "./office-hours-setting-card";

const DEFAULT_DAYS = ["MON", "TUE", "WED", "THU", "FRI"];
const DEFAULT_START_TIME = "08:00 AM";
const DEFAULT_END_TIME = "05:30 PM";
function toConfig(inbox: TeamInboxDetail, workspaceZone: string | null): OfficeHoursConfig {
  return {
    enabled: Boolean(inbox.officeHoursEnabled),
    days: inbox.workingDays ? inbox.workingDays.split(",").filter(Boolean) : DEFAULT_DAYS,
    startTime: inbox.startTime || DEFAULT_START_TIME,
    endTime: inbox.endTime || DEFAULT_END_TIME,
    // Preserve the server's UTC fallback for an already active legacy schedule.
    timezone: businessScheduleTimeZone(inbox.timezone, Boolean(inbox.officeHoursEnabled), workspaceZone) ?? "",
    awayMessageEnabled: Boolean(inbox.awayMessageEnabled),
    awayMessage: inbox.outOfOfficeMessage ?? "",
  };
}

function validationError(config: OfficeHoursConfig): string | null {
  if (!config.enabled) return null;
  if (!config.timezone) return "Select a time zone for these office hours.";
  if (config.days.length === 0) return "Select at least one working day.";
  if (config.startTime === config.endTime) return "Start time and end time must be different.";
  return null;
}

function InboxOfficeHours({ inbox, canEdit, workspaceZone }: {
  inbox: TeamInboxDetail; canEdit: boolean; workspaceZone: string | null;
}) {
  const [savedInbox, setSavedInbox] = useState(inbox);
  const [draft, setDraft] = useState<OfficeHoursConfig | null>(null);
  const [zoneEdited, setZoneEdited] = useState(false);
  const defaults = toConfig(savedInbox, workspaceZone);
  const config = draft ? { ...draft, timezone: zoneEdited ? draft.timezone : defaults.timezone } : defaults;
  const isDirty = draft !== null;
  const [isSaving, setIsSaving] = useState(false);
  const error = validationError(config);

  const handleChange = (next: OfficeHoursConfig) => {
    if (next.timezone !== config.timezone) setZoneEdited(true);
    setDraft(next);
  };

  const handleSave = async () => {
    try {
      setIsSaving(true);
      const updated = await conversationService.updateTeamInbox(inbox.id, {
        officeHoursEnabled: config.enabled,
        workingDays: config.days.join(","),
        startTime: config.startTime,
        endTime: config.endTime,
        timezone: config.enabled || zoneEdited || savedInbox.timezone ? config.timezone : undefined,
        awayMessageEnabled: config.awayMessageEnabled,
        outOfOfficeMessage: config.awayMessage.trim(),
      });
      setSavedInbox(updated);
      setDraft(null);
      setZoneEdited(false);
      toast.success(`Office hours saved for ${inbox.name}`);
    } catch (err) {
      console.error("Failed to save office hours", err);
      toast.error("Failed to save office hours");
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="space-y-3">
      <OfficeHoursSettingCard config={config} onChange={handleChange} title={inbox.name} disabled={!canEdit || isSaving} />
      {canEdit && (
        <div className="flex items-center justify-end gap-3 px-1">
          {isDirty && error && <span className="text-xs text-amber-400 font-medium">{error}</span>}
          <button
            type="button"
            disabled={!isDirty || Boolean(error) || isSaving}
            onClick={handleSave}
            className="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-40"
          >
            {isSaving ? "Saving..." : "Save changes"}
          </button>
        </div>
      )}
    </div>
  );
}

export function OfficeHoursSettings() {
  const tenantId = useActiveWorkspace();
  const workspaceZone = useWorkspaceSchedulingTimezone();
  const { can } = usePermissions();
  const canEdit = can(PERMISSIONS.settings.teams);

  const [inboxes, setInboxes] = useState<TeamInboxDetail[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [hasError, setHasError] = useState(false);

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    conversationService
      .getDetailedInboxesByTenant(tenantId)
      .then((loaded) => {
        if (!cancelled) setInboxes(loaded);
      })
      .catch((err) => {
        console.error("Failed to load team inboxes", err);
        if (!cancelled) setHasError(true);
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* Top Header Bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon name="hours" className="h-4.5 w-4.5 text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold text-white tracking-tight">Office hours</h1>
            <p className="text-xs text-slate-400 hidden sm:block">
              Set business working hours for each team inbox to control auto-reply rules and availability.
            </p>
          </div>
        </div>

        <Link
          href="/dashboard/settings?tab=team-inbox"
          className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-semibold text-slate-200 hover:bg-white/10 hover:text-white transition"
        >
          <PlusOutlined className="text-xs" />
          Manage inboxes
        </Link>
      </div>

      {/* Main Content Area */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6">
        {isLoading ? (
          <div className="py-12 text-center text-xs text-slate-500">
            <div className="h-5 w-5 mx-auto mb-2 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
            Loading office hours configurations...
          </div>
        ) : hasError ? (
          <div className="py-8 text-center text-xs text-rose-400 bg-rose-500/5 rounded-2xl border border-rose-500/10">
            Failed to load team inboxes. Please try refreshing.
          </div>
        ) : inboxes.length === 0 ? (
          <div className="flex flex-col items-center justify-center p-12 text-center rounded-2xl border border-dashed border-white/10 bg-[#12131a] space-y-3">
            <div className="h-10 w-10 rounded-xl bg-white/5 flex items-center justify-center text-slate-400">
              <SettingsIcon name="hours" className="h-5 w-5 text-slate-400" />
            </div>
            <div className="space-y-1">
              <h3 className="text-sm font-semibold text-white">No team inboxes found</h3>
              <p className="text-xs text-slate-400 max-w-xs">
                Create a team inbox first to configure custom operating hours and email auto-replies.
              </p>
            </div>
            <Link
              href="/dashboard/settings?tab=team-inbox"
              className="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-500 transition shadow-md shadow-indigo-600/20"
            >
              <PlusOutlined className="text-xs" />
              Create a team inbox
            </Link>
          </div>
        ) : (
          <div className="space-y-5">
            {inboxes.map((inbox) => (
              <InboxOfficeHours key={inbox.id} inbox={inbox} canEdit={canEdit} workspaceZone={workspaceZone} />
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
