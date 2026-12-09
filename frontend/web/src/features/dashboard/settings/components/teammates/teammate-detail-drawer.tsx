"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useEffect, useMemo, useState } from "react";
import {
  CustomRole,
  DEFAULT_PERMISSION_CATALOG,
  ModulePermissionSchema,
  TeamInboxOption,
  Teammate,
  membershipService,
} from "@/services/membership.service";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import {
  AUTO_SELECT_CHILDREN_ON_PARENT,
  PERMISSION_PARENT,
} from "@/constants/permission-dependencies";
import { toast } from "@/components/ui/toast";
import { getActionErrorFeedback } from "@/lib/action-error";
import { StatusBadge } from "./status-badge";

interface TeammateDetailDrawerProps {
  teammate: Teammate | null;
  tenantId: string;
  canManage: boolean;
  isSelf: boolean;
  teamInboxes: TeamInboxOption[];
  onClose: () => void;
  onUpdated: () => Promise<void> | void;
  onRemoved: () => Promise<void> | void;
}

type RoleOptionValue = "OWNER" | "ADMIN" | "AGENT" | `CUSTOM:${string}`;

function buildInitialPermissions(
  tm: Teammate,
  catalog: ModulePermissionSchema[],
): Record<string, any> {
  if (tm.effectivePermissions) {
    return JSON.parse(JSON.stringify(tm.effectivePermissions));
  }
  if (tm.customPermissions && Object.keys(tm.customPermissions).length > 0) {
    return JSON.parse(JSON.stringify(tm.customPermissions));
  }
  const defaults: Record<string, any> = {};
  const isFullAccess = tm.role === "OWNER" || tm.role === "ADMIN";
  for (const mod of catalog) {
    if (mod.key === "copilot") {
      defaults[mod.key] = {
        access: tm.copilotAccess === "Off" ? "OFF" : "UNLIMITED_USAGE",
      };
    } else if (mod.controlType === "SCOPE_SELECT") {
      defaults[mod.key] = { access: isFullAccess ? "ALL_CONVERSATIONS" : "ASSIGNED_TO_THEIR_TEAMS_ONLY" };
    } else if (isFullAccess) {
      defaults[mod.key] = {
        access: "ALL",
        granted: (mod.permissions || []).map((p) => p.key),
      };
    } else {
      defaults[mod.key] = {
        access: "SOME",
        granted: [],
      };
    }
  }
  return defaults;
}

export function TeammateDetailDrawer({
  teammate,
  tenantId,
  canManage,
  isSelf,
  teamInboxes,
  onClose,
  onUpdated,
  onRemoved,
}: TeammateDetailDrawerProps) {
  const timezone = useWorkspaceTimezone();
  const [catalog, setCatalog] = useState<ModulePermissionSchema[]>(
    DEFAULT_PERMISSION_CATALOG,
  );
  const [roleList, setRoleList] = useState<{
    tenantId: string;
    teammateId: string;
    roles: CustomRole[] | null;
  } | null>(null);
  const [seatType, setSeatType] = useState<"FULL_SEAT" | "LITE_SEAT">(
    "FULL_SEAT",
  );
  const [roleValue, setRoleValue] = useState<RoleOptionValue>("AGENT");
  const [permissions, setPermissions] = useState<Record<string, any>>({});
  const [permissionsTouched, setPermissionsTouched] = useState(false);
  const [clearOverridesPending, setClearOverridesPending] = useState(false);
  const [expandedModules, setExpandedModules] = useState<Record<string, boolean>>(
    {},
  );
  const [selectedInboxIds, setSelectedInboxIds] = useState<string[]>([]);

  const [savingPerms, setSavingPerms] = useState(false);
  const [savingInboxes, setSavingInboxes] = useState(false);
  const [togglingStatus, setTogglingStatus] = useState(false);
  const [removing, setRemoving] = useState(false);
  const [confirmSuspendOpen, setConfirmSuspendOpen] = useState(false);
  const [confirmRemoveOpen, setConfirmRemoveOpen] = useState(false);

  const editable = Boolean(
    teammate && canManage && !isSelf && teammate.role !== "OWNER",
  );
  const teammateId = teammate?.id;
  const currentRoleList = roleList?.tenantId === tenantId && roleList.teammateId === teammateId
    ? roleList
    : null;
  const allLoadedRoles = currentRoleList?.roles ?? [];
  const customRoles = useMemo(
    () => allLoadedRoles.filter((role) => !role.isSystem),
    [allLoadedRoles],
  );
  const rolesLoading = editable && currentRoleList === null;
  const rolesLoadFailed = currentRoleList?.roles === null;

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    void membershipService.getPermissionSchema()
      .then((schema) => {
        if (active && schema?.length) setCatalog(schema);
      })
      .catch(() => {
        if (active) setCatalog(DEFAULT_PERMISSION_CATALOG);
      });
    return () => {
      active = false;
    };
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId || !teammateId || !editable) return;
    let active = true;
    void membershipService.getCustomRoles(tenantId)
      .then((roles) => {
        if (active) setRoleList({ tenantId, teammateId, roles });
      })
      .catch(() => {
        if (active) setRoleList({ tenantId, teammateId, roles: null });
      });
    return () => {
      active = false;
      setRoleList((current) => current?.tenantId === tenantId && current.teammateId === teammateId
        ? null
        : current);
    };
  }, [tenantId, teammateId, editable]);

  useEffect(() => {
    if (!teammate) return;
    setSeatType(teammate.seatType === "LITE_SEAT" ? "LITE_SEAT" : "FULL_SEAT");
    if (teammate.role === "OWNER") {
      setRoleValue("OWNER");
    } else if (teammate.role === "CUSTOM" && teammate.customRoleId) {
      setRoleValue(`CUSTOM:${teammate.customRoleId}`);
    } else if (teammate.role === "ADMIN") {
      setRoleValue("ADMIN");
    } else {
      setRoleValue("AGENT");
    }
    setPermissions(buildInitialPermissions(teammate, catalog));
    setPermissionsTouched(false);
    setClearOverridesPending(false);
    setSelectedInboxIds(teammate.teamIds ?? []);
    setExpandedModules({});
  }, [teammate, catalog]);

  const activeTeamInboxes = useMemo(
    () => teamInboxes.filter((i) => !i.isArchived),
    [teamInboxes],
  );

  if (!teammate) return null;

  const currentRoleValue = teammate.role === "CUSTOM" && teammate.customRoleId
    ? `CUSTOM:${teammate.customRoleId}` : teammate.role;
  const rolePending = roleValue !== currentRoleValue;
  const hasSavedOverrides = Object.keys(teammate.customPermissions ?? {}).length > 0;
  const canEditPermissions = editable && !rolePending;

  const statusDisplay =
    teammate.status === "SUSPENDED" ? "Suspended" : "Active";

  const resolveRolePermissions = (targetRole: RoleOptionValue): Record<string, any> => {
    if (targetRole.startsWith("CUSTOM:")) {
      const roleId = targetRole.slice("CUSTOM:".length);
      const found = customRoles.find((r) => r.id === roleId);
      if (found?.permissions) {
        return JSON.parse(JSON.stringify(found.permissions));
      }
      return {};
    }
    const systemMatch = allLoadedRoles.find(
      (r) => r.isSystem && r.name.trim().toUpperCase() === targetRole,
    );
    if (systemMatch?.permissions) {
      return JSON.parse(JSON.stringify(systemMatch.permissions));
    }
    if (targetRole === "ADMIN") {
      const nextPerms: Record<string, any> = {};
      for (const mod of catalog) {
        if (mod.key === "copilot") {
          nextPerms[mod.key] = { access: "UNLIMITED_USAGE" };
        } else if (mod.controlType === "SCOPE_SELECT") {
          nextPerms[mod.key] = { access: "ALL_CONVERSATIONS" };
        } else {
          nextPerms[mod.key] = {
            access: "ALL",
            granted: (mod.permissions || []).map((p) => p.key),
          };
        }
      }
      return nextPerms;
    }
    return {};
  };

  const handleRoleChange = (next: RoleOptionValue) => {
    setRoleValue(next);
    setPermissionsTouched(false);
    setClearOverridesPending(false);
    if (next === currentRoleValue) {
      setPermissions(buildInitialPermissions(teammate, catalog));
    } else {
      setPermissions(resolveRolePermissions(next));
    }
  };

  const handleResetToRole = () => {
    if (!editable) return;
    setPermissions(resolveRolePermissions(roleValue));
    setPermissionsTouched(false);
    setClearOverridesPending(hasSavedOverrides);
  };

  const handleUndoReset = () => {
    setPermissions(buildInitialPermissions(teammate, catalog));
    setPermissionsTouched(false);
    setClearOverridesPending(false);
  };

  const toggleModulePermission = (moduleKey: string, permKey: string) => {
    setPermissionsTouched(true);
    setClearOverridesPending(false);
    setPermissions((prev) => {
      const current = prev[moduleKey] || { access: "SOME", granted: [] };
      const modSchema = catalog.find((m) => m.key === moduleKey);
      const allKeys = (modSchema?.permissions || []).map((p) => p.key);
      const currentSet = new Set<string>(
        current.access === "ALL" ? allKeys : current.granted || [],
      );
      const isEnabling = !currentSet.has(permKey);
      if (isEnabling) {
        currentSet.add(permKey);
        const parentKey = PERMISSION_PARENT[permKey];
        if (parentKey && allKeys.includes(parentKey)) {
          currentSet.add(parentKey);
        }
        if (AUTO_SELECT_CHILDREN_ON_PARENT.has(permKey)) {
          for (const [childKey, parent] of Object.entries(PERMISSION_PARENT)) {
            if (parent === permKey && allKeys.includes(childKey)) {
              currentSet.add(childKey);
            }
          }
        }
      } else {
        currentSet.delete(permKey);
        for (const [childKey, parent] of Object.entries(PERMISSION_PARENT)) {
          if (parent === permKey) {
            currentSet.delete(childKey);
          }
        }
      }
      const nextGranted = Array.from(currentSet);
      const nextAccess =
        nextGranted.length === 0
          ? "NONE"
          : nextGranted.length === allKeys.length
            ? "ALL"
            : "SOME";

      const nextState: Record<string, any> = {
        ...prev,
        [moduleKey]: {
          ...current,
          access: nextAccess,
          granted: nextGranted,
        },
      };

      // Auto-enable settings:teams when granting Team Inbox routing (Round Robin / Balanced)
      // so the teammate can actually save Team Inbox routing changes.
      const autoSettingKey =
        permKey === "inbox:round_robin" || permKey === "inbox:workload_manage"
          ? "settings:teams"
          : null;
      if (isEnabling && autoSettingKey) {
        const settingsSchema = catalog.find((m) => m.key === "settings");
        const allSettingsKeys = (settingsSchema?.permissions || []).map(
          (p) => p.key,
        );
        const curSettings = nextState.settings || { access: "SOME", granted: [] };
        const settingsSet = new Set<string>(
          curSettings.access === "ALL"
            ? allSettingsKeys
            : curSettings.granted || [],
        );
        settingsSet.add(autoSettingKey);
        const nextSettingsGranted = Array.from(settingsSet);
        nextState.settings = {
          ...curSettings,
          access:
            allSettingsKeys.length > 0 &&
            nextSettingsGranted.length === allSettingsKeys.length
              ? "ALL"
              : "SOME",
          granted: nextSettingsGranted,
        };
      }

      return nextState;
    });
  };

  const setModuleAccess = (moduleKey: string, access: string) => {
    setPermissionsTouched(true);
    setClearOverridesPending(false);
    setPermissions((prev) => ({
      ...prev,
      [moduleKey]: {
        ...(prev[moduleKey] || {}),
        access,
      },
    }));
  };

  const handleSavePermissions = async () => {
    if (!editable) return;
    setSavingPerms(true);
    try {
      const isCustom = roleValue.startsWith("CUSTOM:");
      const role: "ADMIN" | "AGENT" | "CUSTOM" = isCustom
        ? "CUSTOM"
        : (roleValue as "ADMIN" | "AGENT");
      const customRoleId = isCustom ? roleValue.slice("CUSTOM:".length) : null;
      const shouldClearOverrides =
        clearOverridesPending && !permissionsTouched && !rolePending;

      await membershipService.updateMemberPermissions(teammate.id, {
        role,
        customRoleId,
        seatType,
        customPermissions: permissionsTouched && !rolePending ? permissions : null,
        clearCustomPermissions: shouldClearOverrides ? true : undefined,
      });
      setClearOverridesPending(false);
      toast.success(`Updated role & permissions for ${teammate.name || teammate.email}`);
      await onUpdated();
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to update teammate permissions");
      toast.error(fb.message);
    } finally {
      setSavingPerms(false);
    }
  };

  const handleSaveInboxes = async () => {
    if (!canManage) return;
    setSavingInboxes(true);
    try {
      await membershipService.syncMemberInboxes(teammate.id, selectedInboxIds);
      toast.success(`Updated team inboxes for ${teammate.name || teammate.email}`);
      await onUpdated();
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to update team inboxes");
      toast.error(fb.message);
    } finally {
      setSavingInboxes(false);
    }
  };

  const handleToggleStatus = async (nextStatus: "ACTIVE" | "SUSPENDED") => {
    if (!editable) return;
    setTogglingStatus(true);
    try {
      await membershipService.quickUpdateTeammate(teammate.id, {
        status: nextStatus,
      });
      toast.success(
        nextStatus === "SUSPENDED"
          ? `Suspended ${teammate.name || teammate.email}`
          : `Reactivated ${teammate.name || teammate.email}`,
      );
      setConfirmSuspendOpen(false);
      await onUpdated();
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to update teammate status");
      toast.error(fb.message);
    } finally {
      setTogglingStatus(false);
    }
  };

  const handleRemoveMember = async () => {
    if (!editable) return;
    setRemoving(true);
    try {
      await membershipService.removeMember(teammate.id);
      toast.success(`Removed ${teammate.name || teammate.email} from workspace`);
      setConfirmRemoveOpen(false);
      await onRemoved();
      onClose();
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to remove teammate");
      toast.error(fb.message);
    } finally {
      setRemoving(false);
    }
  };

  return (
    <>
      <div
        className="fixed inset-0 z-50 flex justify-end bg-black/60 backdrop-blur-xs"
        onClick={onClose}
      >
        <aside
          onClick={(e) => e.stopPropagation()}
          className="flex h-full w-full max-w-xl flex-col border-l border-white/10 bg-[#0f1119] text-slate-200 shadow-2xl"
        >
          {/* Header */}
          <div className="flex items-start justify-between gap-4 border-b border-white/10 px-6 py-5">
            <div className="flex min-w-0 items-center gap-3.5">
              {teammate.avatarUrl ? (
                <img
                  src={teammate.avatarUrl}
                  alt={teammate.name}
                  className="h-11 w-11 shrink-0 rounded-full object-cover ring-1 ring-white/10"
                />
              ) : (
                <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-indigo-500/20 text-sm font-bold text-indigo-300 ring-1 ring-indigo-500/30">
                  {(teammate.name || teammate.email || "T")
                    .slice(0, 2)
                    .toUpperCase()}
                </div>
              )}
              <div className="min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <h2 className="truncate text-base font-bold text-white">
                    {teammate.name || "Teammate"}
                  </h2>
                  {isSelf && (
                    <span className="rounded bg-white/10 px-1.5 py-0.5 text-[10px] font-semibold text-slate-300">
                      You
                    </span>
                  )}
                  <StatusBadge status={statusDisplay} />
                </div>
                <p className="truncate text-xs text-slate-400">
                  {teammate.email}
                </p>
                <p className="mt-0.5 text-[11px] text-slate-500">
                  Joined {formatWorkspaceTimestamp(teammate.joinedAt, timezone, "en-US", { year: "numeric", month: "short", day: "numeric" })}
                </p>
              </div>
            </div>
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg p-1.5 text-slate-400 transition hover:bg-white/10 hover:text-white"
              aria-label="Close drawer"
            >
              ✕
            </button>
          </div>

          {/* Body */}
          <div className="flex-1 space-y-6 overflow-y-auto px-6 py-5">
            {!editable && (
              <div className="rounded-xl border border-amber-500/20 bg-amber-500/10 px-4 py-3 text-xs text-amber-200">
                {teammate.role === "OWNER"
                  ? "Workspace Owners have complete access and cannot be modified here. Manage ownership in Workspace Owners settings."
                  : isSelf
                    ? "You cannot change your own role, seat, or status."
                    : "You have read-only access to teammate settings."}
              </div>
            )}

            {/* Section 1: Seat & Role */}
            <section className="space-y-4 rounded-xl border border-white/8 bg-white/[0.02] p-4">
              <div>
                <h3 className="text-sm font-semibold text-white">
                  Seat & Role
                </h3>
                <p className="text-xs text-slate-400">
                  Choose seat type and workspace role. Changes take effect immediately.
                </p>
              </div>

              <div className="grid grid-cols-2 gap-2.5">
                {(
                  [
                    {
                      value: "FULL_SEAT",
                      title: "Full seat",
                      desc: "Reply to customers & full workspace access",
                    },
                    {
                      value: "LITE_SEAT",
                      title: "Lite seat",
                      desc: "Internal notes & read-only collaboration",
                    },
                  ] as const
                ).map((opt) => (
                  <button
                    key={opt.value}
                    type="button"
                    disabled={!editable}
                    onClick={() => {
                      setSeatType(opt.value);
                      if (opt.value === "LITE_SEAT") {
                        setPermissions((prev) => {
                          const next: Record<string, any> = { ...prev, copilot: { access: "OFF" } };
                          for (const mod of catalog) {
                            if (mod.controlType !== "CHECKBOX_LIST") continue;
                            const perms = mod.permissions || [];
                            const allowedSet = new Set(perms.filter((p) => p.liteAllowed).map((p) => p.key));
                            const cur = prev[mod.key] || {};
                            const currentKeys: string[] =
                              cur.access === "ALL" ? perms.map((p) => p.key) : cur.granted || [];
                            const kept = currentKeys.filter((k) => allowedSet.has(k));
                            next[mod.key] = {
                              ...cur,
                              access: kept.length === 0 ? "NONE" : "SOME",
                              granted: kept,
                            };
                          }
                          return next;
                        });
                      }
                    }}
                    className={`rounded-xl border p-3 text-left transition ${
                      seatType === opt.value
                        ? "border-orange-500/60 bg-orange-500/10 text-white"
                        : "border-white/10 bg-white/[0.02] text-slate-300 hover:border-white/20"
                    } disabled:cursor-not-allowed disabled:opacity-60`}
                  >
                    <div className="text-xs font-semibold">{opt.title}</div>
                    <div className="mt-0.5 text-[11px] text-slate-400">
                      {opt.desc}
                    </div>
                  </button>
                ))}
              </div>

              <div>
                <label className="mb-1.5 block text-xs font-medium text-slate-300">
                  Role
                </label>
                <select
                  value={roleValue}
                  disabled={!editable || rolesLoading}
                  onChange={(e) =>
                    handleRoleChange(e.target.value as RoleOptionValue)
                  }
                  className="w-full rounded-xl border border-white/10 bg-[#141722] px-3 py-2 text-sm text-white outline-none focus:border-orange-500/50 disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {teammate.role === "OWNER" && (
                    <option value="OWNER">Owner — Complete Access</option>
                  )}
                  <option value="ADMIN">Admin — Complete Access</option>
                  <option value="AGENT">Agent — Standard Support Access</option>
                  {roleValue.startsWith("CUSTOM:") &&
                    !customRoles.some((role) => `CUSTOM:${role.id}` === roleValue) && (
                      <option value={roleValue} disabled>
                        Custom: {teammate.customRoleName ?? "Assigned role"}
                      </option>
                    )}
                  {customRoles.map((r) => (
                    <option key={r.id} value={`CUSTOM:${r.id}`}>
                      Custom: {r.name}
                    </option>
                  ))}
                </select>
                {rolesLoading && <p className="mt-1 text-xs text-slate-400">Loading custom roles...</p>}
                {rolesLoadFailed && (
                  <p className="mt-1 text-xs text-orange-300">
                    Could not load custom roles. Close and reopen this panel to try again.
                  </p>
                )}
              </div>

              {/* Granular Module Permissions */}
              <div className="space-y-2 pt-1">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold uppercase tracking-wider text-slate-400">
                    Module permissions
                  </span>
                  {!rolePending &&
                    (permissionsTouched || (hasSavedOverrides && !clearOverridesPending)) && (
                      <div className="flex items-center gap-2">
                        <span className="rounded bg-orange-500/15 px-2 py-0.5 text-[10px] font-medium text-orange-300">
                          Custom overrides
                        </span>
                        {editable && !rolesLoading && (
                          <button
                            type="button"
                            onClick={handleResetToRole}
                            className="cursor-pointer rounded-md border border-white/10 bg-white/[0.04] px-2 py-0.5 text-[11px] font-medium text-slate-300 transition hover:border-white/20 hover:bg-white/10 hover:text-white"
                          >
                            Reset to role
                          </button>
                        )}
                      </div>
                    )}
                </div>
                {rolePending && hasSavedOverrides ? (
                  <p className="text-xs text-orange-300">
                    Saving the new role will replace this teammate’s current permission overrides with the new role’s permissions.
                  </p>
                ) : !rolePending && clearOverridesPending && !permissionsTouched ? (
                  <div className="flex items-center justify-between gap-2 rounded-lg border border-sky-500/20 bg-sky-500/10 px-3 py-2 text-xs text-sky-200">
                    <span>
                      Custom overrides will be removed when you click Save role &amp; permissions.
                    </span>
                    <button
                      type="button"
                      onClick={handleUndoReset}
                      className="shrink-0 cursor-pointer font-semibold text-sky-300 underline decoration-sky-300/40 underline-offset-2 hover:text-white"
                    >
                      Undo
                    </button>
                  </div>
                ) : !rolePending && (permissionsTouched || hasSavedOverrides) ? (
                  <p className="text-xs text-slate-400">
                    These permissions override the assigned role for this teammate. Changes to that role do not replace these overrides.
                  </p>
                ) : null}

                <div className="divide-y divide-white/5 overflow-hidden rounded-xl border border-white/8 bg-[#12141e]">
                  {catalog.map((mod) => {
                    const modState = permissions[mod.key] || {};
                    const isExpanded = Boolean(expandedModules[mod.key]);
                    const permsList = mod.permissions || [];
                    const grantedSet = new Set<string>(
                      modState.access === "ALL"
                        ? permsList.map((p) => p.key)
                        : modState.granted || [],
                    );
                    const enabledCount = permsList.filter((perm) => {
                      const lockedByLite =
                        seatType === "LITE_SEAT" && !perm.liteAllowed;
                      return !lockedByLite && grantedSet.has(perm.key);
                    }).length;

                    return (
                      <div key={mod.key} className="p-3">
                        <div className="flex items-center justify-between gap-3">
                          <div className="min-w-0">
                            <div className="text-xs font-semibold text-white">
                              {mod.name}
                            </div>
                            {mod.controlType === "CHECKBOX_LIST" && (
                              <div className="text-[11px] text-slate-400">
                                {enabledCount} / {permsList.length} enabled
                              </div>
                            )}
                          </div>

                          {mod.controlType === "BOOLEAN" ||
                          mod.controlType === "SCOPE_SELECT" ? (
                            <select
                              disabled={
                                !canEditPermissions ||
                                (seatType === "LITE_SEAT" && mod.key === "copilot")
                              }
                              value={
                                seatType === "LITE_SEAT" && mod.key === "copilot"
                                  ? "OFF"
                                  : mod.key === "copilot" &&
                                      (teammate.role === "OWNER" || !modState.access)
                                    ? teammate.role === "OWNER" ||
                                      teammate.copilotAccess !== "Off"
                                      ? "UNLIMITED_USAGE"
                                      : "OFF"
                                    : modState.access ||
                                      (mod.controlType === "SCOPE_SELECT" ? "" : mod.options?.[0]?.value) ||
                                      ""
                              }
                              onChange={(e) =>
                                setModuleAccess(mod.key, e.target.value)
                              }
                              className="max-w-[220px] rounded-lg border border-white/10 bg-[#191d2b] px-2.5 py-1.5 text-xs text-white outline-none disabled:opacity-60"
                            >
                              {mod.controlType === "SCOPE_SELECT" && !modState.access && (
                                <option value="" disabled>Not set</option>
                              )}
                              {modState.access === "ALL_EXCEPT_ASSIGNED_TO" && (
                                <option value="ALL_EXCEPT_ASSIGNED_TO" disabled>Legacy — select a supported scope</option>
                              )}
                              {(mod.options || []).map((opt) => (
                                <option key={opt.value} value={opt.value}>
                                  {opt.label}
                                </option>
                              ))}
                            </select>
                          ) : (
                            <button
                              type="button"
                              onClick={() =>
                                setExpandedModules((prev) => ({
                                  ...prev,
                                  [mod.key]: !prev[mod.key],
                                }))
                              }
                              className="rounded-lg border border-white/10 px-2.5 py-1 text-[11px] font-medium text-slate-300 transition hover:bg-white/5 hover:text-white"
                            >
                              {isExpanded ? "Hide" : "Configure"}
                            </button>
                          )}
                        </div>

                        {mod.controlType === "CHECKBOX_LIST" && isExpanded && (
                          <div className="mt-3 space-y-1.5 border-t border-white/5 pt-2.5">
                            {permsList.map((perm) => {
                              const lockedByLite =
                                seatType === "LITE_SEAT" && !perm.liteAllowed;
                              const checked =
                                !lockedByLite && grantedSet.has(perm.key);
                              return (
                                <label
                                  key={perm.key}
                                  className={`flex items-start gap-2.5 rounded-lg px-2 py-1 text-xs ${
                                    perm.indented ? "pl-6" : ""
                                  } ${
                                    lockedByLite || !canEditPermissions
                                      ? "cursor-not-allowed opacity-50"
                                      : "cursor-pointer hover:bg-white/5"
                                  }`}
                                >
                                  <input
                                    type="checkbox"
                                    disabled={!canEditPermissions || lockedByLite}
                                    checked={checked}
                                    onChange={() =>
                                      toggleModulePermission(mod.key, perm.key)
                                    }
                                    className="mt-0.5 accent-orange-500"
                                  />
                                  <span className="text-slate-300">
                                    {perm.label}
                                    {lockedByLite && (
                                      <span className="ml-1.5 text-[10px] text-amber-400">
                                        (Full seat only)
                                      </span>
                                    )}
                                  </span>
                                </label>
                              );
                            })}
                          </div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>

              {editable && (
                <div className="flex justify-end pt-1">
                  <button
                    type="button"
                    disabled={savingPerms}
                    onClick={handleSavePermissions}
                    className="rounded-xl bg-orange-500 px-4 py-2 text-xs font-semibold text-white transition hover:bg-orange-400 disabled:opacity-50"
                  >
                    {savingPerms ? "Saving..." : "Save role & permissions"}
                  </button>
                </div>
              )}
            </section>

            {/* Section 2: Team Inboxes */}
            <section className="space-y-3 rounded-xl border border-white/8 bg-white/[0.02] p-4">
              <div>
                <h3 className="text-sm font-semibold text-white">
                  Team Inboxes
                </h3>
                <p className="text-xs text-slate-400">
                  Assign this teammate to the team inboxes they handle.
                </p>
              </div>

              {activeTeamInboxes.length === 0 ? (
                <p className="text-xs text-slate-500">
                  No active team inboxes found in this workspace.
                </p>
              ) : (
                <div className="max-h-48 space-y-1.5 overflow-y-auto pr-1">
                  {activeTeamInboxes.map((inbox) => {
                    const checked = selectedInboxIds.includes(inbox.id);
                    return (
                      <label
                        key={inbox.id}
                        className={`flex items-center justify-between rounded-lg border px-3 py-2 text-xs transition ${
                          checked
                            ? "border-orange-500/40 bg-orange-500/10 text-white"
                            : "border-white/8 bg-white/[0.02] text-slate-300 hover:bg-white/5"
                        } ${!canManage ? "cursor-not-allowed opacity-60" : "cursor-pointer"}`}
                      >
                        <div className="flex items-center gap-2.5">
                          <input
                            type="checkbox"
                            disabled={!canManage}
                            checked={checked}
                            onChange={() =>
                              setSelectedInboxIds((prev) =>
                                prev.includes(inbox.id)
                                  ? prev.filter((id) => id !== inbox.id)
                                  : [...prev, inbox.id],
                              )
                            }
                            className="accent-orange-500"
                          />
                          <span className="font-medium">{inbox.name}</span>
                        </div>
                      </label>
                    );
                  })}
                </div>
              )}

              {canManage && activeTeamInboxes.length > 0 && (
                <div className="flex justify-end pt-1">
                  <button
                    type="button"
                    disabled={savingInboxes}
                    onClick={handleSaveInboxes}
                    className="rounded-xl border border-white/15 bg-white/8 px-4 py-2 text-xs font-semibold text-white transition hover:bg-white/15 disabled:opacity-50"
                  >
                    {savingInboxes ? "Saving..." : "Save team inboxes"}
                  </button>
                </div>
              )}
            </section>

            {/* Section 3: Danger Zone */}
            {editable && (
              <section className="space-y-3 rounded-xl border border-rose-500/20 bg-rose-500/[0.04] p-4">
                <h3 className="text-sm font-semibold text-rose-300">
                  Account actions
                </h3>
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <div className="text-xs font-semibold text-white">
                      {teammate.status === "SUSPENDED"
                        ? "Reactivate teammate"
                        : "Suspend teammate"}
                    </div>
                    <div className="text-[11px] text-slate-400">
                      {teammate.status === "SUSPENDED"
                        ? "Restore workspace access and occupy an active seat."
                        : "Temporarily block workspace access and free up their seat."}
                    </div>
                  </div>
                  <button
                    type="button"
                    disabled={togglingStatus}
                    onClick={() =>
                      teammate.status === "SUSPENDED"
                        ? handleToggleStatus("ACTIVE")
                        : setConfirmSuspendOpen(true)
                    }
                    className="rounded-xl border border-amber-500/40 bg-amber-500/15 px-3.5 py-1.5 text-xs font-semibold text-amber-200 transition hover:bg-amber-500/25 disabled:opacity-50"
                  >
                    {togglingStatus
                      ? "Updating..."
                      : teammate.status === "SUSPENDED"
                        ? "Reactivate"
                        : "Suspend"}
                  </button>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 border-t border-rose-500/15 pt-3">
                  <div>
                    <div className="text-xs font-semibold text-white">
                      Remove from workspace
                    </div>
                    <div className="text-[11px] text-slate-400">
                      Permanently revoke membership and remove from all team inboxes.
                    </div>
                  </div>
                  <button
                    type="button"
                    disabled={removing}
                    onClick={() => setConfirmRemoveOpen(true)}
                    className="rounded-xl border border-rose-500/40 bg-rose-500/20 px-3.5 py-1.5 text-xs font-semibold text-rose-200 transition hover:bg-rose-500/30 disabled:opacity-50"
                  >
                    {removing ? "Removing..." : "Remove"}
                  </button>
                </div>
              </section>
            )}
          </div>
        </aside>
      </div>

      <ConfirmModal
        isOpen={confirmSuspendOpen}
        title="Suspend teammate?"
        description={`Suspend ${teammate.name || teammate.email}? They will immediately lose access to this workspace and free up 1 active seat.`}
        confirmText="Suspend"
        variant="warning"
        isLoading={togglingStatus}
        onClose={() => setConfirmSuspendOpen(false)}
        onConfirm={() => handleToggleStatus("SUSPENDED")}
      />

      <ConfirmModal
        isOpen={confirmRemoveOpen}
        title="Remove teammate from workspace?"
        description={`Remove ${teammate.name || teammate.email} permanently? They will lose all access and be unassigned from all team inboxes.`}
        confirmText="Remove teammate"
        variant="danger"
        isLoading={removing}
        onClose={() => setConfirmRemoveOpen(false)}
        onConfirm={handleRemoveMember}
      />
    </>
  );
}
