"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { conversationService, type TeamInboxDetail } from "@/services/conversation.service";
import { OfficeHoursConfig, OfficeHoursSettingCard } from "./office-hours-setting-card";

const DEFAULT_DAYS = ["MON", "TUE", "WED", "THU", "FRI"];
const DEFAULT_START_TIME = "08:00 AM";
const DEFAULT_END_TIME = "05:30 PM";
const DEFAULT_TIMEZONE = "Asia/Ho_Chi_Minh";

function toConfig(inbox: TeamInboxDetail): OfficeHoursConfig {
  return {
    enabled: Boolean(inbox.officeHoursEnabled),
    days: inbox.workingDays ? inbox.workingDays.split(",").filter(Boolean) : DEFAULT_DAYS,
    startTime: inbox.startTime || DEFAULT_START_TIME,
    endTime: inbox.endTime || DEFAULT_END_TIME,
    timezone: inbox.timezone || DEFAULT_TIMEZONE,
  };
}

function validationError(config: OfficeHoursConfig): string | null {
  if (!config.enabled) return null;
  if (config.days.length === 0) return "Select at least one working day.";
  if (config.startTime === config.endTime) return "Start time and end time must be different.";
  return null;
}

function InboxOfficeHours({ inbox, canEdit }: { inbox: TeamInboxDetail; canEdit: boolean }) {
  const [config, setConfig] = useState(() => toConfig(inbox));
  const [isDirty, setIsDirty] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  const error = validationError(config);

  const handleChange = (next: OfficeHoursConfig) => {
    setConfig(next);
    setIsDirty(true);
  };

  const handleSave = async () => {
    try {
      setIsSaving(true);
      await conversationService.updateTeamInbox(inbox.id, {
        officeHoursEnabled: config.enabled,
        workingDays: config.days.join(","),
        startTime: config.startTime,
        endTime: config.endTime,
        timezone: config.timezone,
      });
      setIsDirty(false);
      toast.success(`Office hours saved for ${inbox.name}`);
    } catch (err) {
      console.error("Failed to save office hours", err);
      toast.error("Failed to save office hours");
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="space-y-2">
      <OfficeHoursSettingCard config={config} onChange={handleChange} title={inbox.name} disabled={!canEdit} />
      {canEdit && (
        <div className="flex items-center justify-end gap-3">
          {isDirty && error && <span className="text-xs text-amber-400">{error}</span>}
          <button
            type="button"
            disabled={!isDirty || Boolean(error) || isSaving}
            onClick={handleSave}
            className="rounded-lg bg-orange-500 px-4 py-1.5 text-xs font-bold text-white transition hover:bg-orange-600 disabled:cursor-not-allowed disabled:opacity-40"
          >
            {isSaving ? "Saving..." : "Save"}
          </button>
        </div>
      )}
    </div>
  );
}

export function OfficeHoursSettings() {
  const tenantId = useActiveWorkspace();
  const { isSuperAdmin, userRole } = usePermissions();
  const canEdit = isSuperAdmin || userRole === "ADMIN";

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
    <div className="mx-auto w-full max-w-3xl flex-1 space-y-6 overflow-y-auto bg-[#161820] p-6 text-slate-100 md:p-8">
      <div>
        <h2 className="text-lg font-bold text-white">Office hours</h2>
        <p className="mt-1 text-sm text-slate-400">
          Set working hours for each team inbox. Office hours currently apply only to email auto-reply rules that use
          the &quot;Outside office hours&quot; trigger.
        </p>
      </div>

      {isLoading ? (
        <div className="py-8 text-center text-sm text-slate-500">Loading...</div>
      ) : hasError ? (
        <div className="py-8 text-center text-sm text-slate-500">Failed to load team inboxes</div>
      ) : inboxes.length === 0 ? (
        <div className="py-8 text-center text-sm text-slate-500">
          <p>No team inboxes yet.</p>
          <Link href="/dashboard/settings?tab=team-inbox" className="mt-1 inline-block text-orange-400 hover:underline">
            Create a team inbox
          </Link>
        </div>
      ) : (
        <div className="space-y-5">
          {inboxes.map((inbox) => (
            <InboxOfficeHours key={inbox.id} inbox={inbox} canEdit={canEdit} />
          ))}
        </div>
      )}
    </div>
  );
}
