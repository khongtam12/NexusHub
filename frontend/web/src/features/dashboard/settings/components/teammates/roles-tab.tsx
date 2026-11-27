"use client";

import { useCallback, useEffect, useState } from "react";
import { membershipService, CustomRole } from "@/services/membership.service";
import { useAuthStore } from "@/stores/auth-store";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { toast } from "@/components/ui/toast";
import { CreateRoleModal } from "./create-role-modal";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { getActionErrorFeedback } from "@/lib/action-error";

function countEnabledModules(permissions?: Record<string, any>): number {
  if (!permissions) return 0;
  return Object.entries(permissions).filter(([key, val]) => {
    if (!val || typeof val !== "object") return false;
    const access = String(val.access || "").toUpperCase();
    if (key === "conversation_access") return Boolean(access);
    return access !== "NONE" && access !== "OFF" && access !== "";
  }).length;
}

export function RolesTab() {
  const { can } = usePermissions();
  const canManageTeammates = can(PERMISSIONS.settings.teammates);

  const [allRoles, setAllRoles] = useState<CustomRole[]>([]);
  const [loading, setLoading] = useState(true);
  const [modalState, setModalState] = useState<{
    open: boolean;
    mode: "create" | "edit" | "view";
    role: CustomRole | null;
  }>({ open: false, mode: "create", role: null });
  const [deleteTarget, setDeleteTarget] = useState<CustomRole | null>(null);
  const [deleting, setDeleting] = useState(false);

  const tenantId =
    (typeof window !== "undefined"
      ? localStorage.getItem("activeWorkspaceId")
      : null) ||
    useAuthStore.getState().user?.lastActiveTenantId ||
    "";

  const fetchRoles = useCallback(async () => {
    if (!tenantId) return;
    try {
      setLoading(true);
      const roles = await membershipService.getCustomRoles(tenantId);
      setAllRoles(roles || []);
    } catch (err) {
      console.error("Failed to fetch roles:", err);
      toast.error("Failed to load roles.");
      setAllRoles([]);
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    void fetchRoles();
  }, [fetchRoles]);

  const handleDelete = async () => {
    if (!deleteTarget) return;
    try {
      setDeleting(true);
      await membershipService.deleteCustomRole(deleteTarget.id);
      setAllRoles((prev) => prev.filter((r) => r.id !== deleteTarget.id));
      toast.success("Deleted custom role successfully!");
      setDeleteTarget(null);
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to delete custom role.");
      toast.error(fb.message);
    } finally {
      setDeleting(false);
    }
  };

  const isSystemRole = (r: CustomRole) =>
    r.isSystem === true ||
    r.id === "SYS_OWNER" ||
    r.id === "SYS_ADMIN" ||
    r.id === "SYS_AGENT";

  const dedupeRoles = (roles: CustomRole[]) => {
    const seen = new Set<string>();
    return roles.filter((role) => {
      const key = role.id || role.name;
      if (seen.has(key)) return false;
      seen.add(key);
      return true;
    });
  };

  const systemRoles = dedupeRoles(allRoles.filter(isSystemRole));
  const customRolesList = dedupeRoles(
    allRoles.filter((r) => !isSystemRole(r)),
  );

  return (
    <div className="space-y-6">
      {/* Top Banner & Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-base font-bold text-white">
            Workspace Roles &amp; Permissions
          </h3>
          <p className="text-xs text-slate-400">
            Inspect standard system roles and manage custom permission templates
            for your team
          </p>
        </div>
        {canManageTeammates && (
          <button
            type="button"
            onClick={() =>
              setModalState({ open: true, mode: "create", role: null })
            }
            className="flex cursor-pointer items-center gap-1.5 rounded-lg bg-orange-600 px-4 py-2 text-xs font-bold text-white shadow transition hover:bg-orange-500"
          >
            <span>+</span>
            <span>Create custom role</span>
          </button>
        )}
      </div>

      {/* Standard Roles Section */}
      <div className="space-y-3">
        <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400">
          Standard System Roles
        </h4>
        {loading ? (
          <div className="flex h-20 items-center justify-center text-xs text-slate-400">
            <div className="flex items-center gap-2">
              <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
              <span>Loading system roles...</span>
            </div>
          </div>
        ) : (
          <div className="grid grid-cols-1 gap-3 md:grid-cols-3">
            {systemRoles.map((role) => (
              <div
                key={role.id}
                className="flex flex-col justify-between space-y-3 rounded-xl border border-white/5 bg-[#0e0f15] p-4 transition hover:border-white/10"
              >
                <div>
                  <div className="mb-1.5 flex items-center justify-between gap-2">
                    <h5 className="text-xs font-bold text-white">
                      {role.name}
                    </h5>
                    <span className="rounded-md border border-white/10 bg-white/5 px-2 py-0.5 text-[9px] font-semibold text-slate-400">
                      System Default
                    </span>
                  </div>
                  <p className="text-[11px] leading-relaxed text-slate-400">
                    {role.description || "System default role"}
                  </p>
                </div>
                <div className="flex items-center justify-between border-t border-white/5 pt-2.5 text-[11px]">
                  <span className="text-slate-500">
                    {role.memberCount || 0} active teammate
                    {(role.memberCount || 0) === 1 ? "" : "s"}
                  </span>
                  <button
                    type="button"
                    onClick={() =>
                      setModalState({ open: true, mode: "view", role })
                    }
                    className="cursor-pointer rounded-md border border-white/10 bg-white/5 px-2.5 py-1 text-[11px] font-medium text-slate-300 transition hover:bg-white/10 hover:text-white"
                  >
                    View permissions
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Custom Roles Section */}
      <div className="space-y-3 pt-2">
        <div className="flex items-center justify-between">
          <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400">
            Custom Roles ({customRolesList.length})
          </h4>
        </div>

        {loading ? (
          <div className="flex h-24 items-center justify-center text-xs text-slate-400">
            <div className="flex items-center gap-2">
              <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
              <span>Loading custom roles...</span>
            </div>
          </div>
        ) : customRolesList.length === 0 ? (
          <div className="space-y-2 rounded-xl border border-dashed border-white/10 bg-[#0e0f15] p-8 text-center">
            <div className="text-xs font-semibold text-slate-300">
              No custom roles created yet
            </div>
            <p className="text-[11px] text-slate-500">
              Create custom roles to assign reusable permission sets to your
              teammates.
            </p>
          </div>
        ) : (
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            {customRolesList.map((role) => {
              const enabledModules = countEnabledModules(role.permissions);
              return (
                <div
                  key={role.id}
                  className="flex items-start justify-between gap-3 rounded-xl border border-white/5 bg-[#0e0f15] p-4 transition hover:border-white/10"
                >
                  <div className="min-w-0 space-y-1">
                    <div className="flex items-center gap-2">
                      <h5 className="truncate text-xs font-bold text-white">
                        {role.name}
                      </h5>
                      <span className="shrink-0 rounded-md border border-indigo-500/20 bg-indigo-500/10 px-2 py-0.5 text-[9px] font-bold text-indigo-400">
                        CUSTOM
                      </span>
                    </div>
                    <p className="text-[11px] leading-relaxed text-slate-400">
                      {role.description || "No description provided."}
                    </p>
                    <div className="flex flex-wrap items-center gap-2 pt-1 text-[10px] text-slate-500">
                      <span>
                        {role.memberCount || 0} active teammate
                        {(role.memberCount || 0) === 1 ? "" : "s"}
                      </span>
                      <span>·</span>
                      <span>
                        {enabledModules} module
                        {enabledModules === 1 ? "" : "s"} configured
                      </span>
                    </div>
                  </div>

                  <div className="flex shrink-0 items-center gap-1.5">
                    {canManageTeammates ? (
                      <>
                        <button
                          type="button"
                          onClick={() =>
                            setModalState({ open: true, mode: "edit", role })
                          }
                          className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-[11px] font-semibold text-slate-300 transition hover:bg-white/10 hover:text-white"
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          onClick={() => setDeleteTarget(role)}
                          className="cursor-pointer rounded-lg border border-red-500/20 bg-red-500/10 px-3 py-1.5 text-[11px] font-semibold text-red-400 transition hover:bg-red-500/20"
                        >
                          Delete
                        </button>
                      </>
                    ) : (
                      <button
                        type="button"
                        onClick={() =>
                          setModalState({ open: true, mode: "view", role })
                        }
                        className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-[11px] font-semibold text-slate-300 transition hover:bg-white/10 hover:text-white"
                      >
                        View
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      {/* Create / Edit / View Role Modal */}
      <CreateRoleModal
        isOpen={modalState.open}
        tenantId={tenantId}
        mode={modalState.mode}
        initialRole={modalState.role}
        onClose={() =>
          setModalState((prev) => ({ ...prev, open: false, role: null }))
        }
        onSuccess={fetchRoles}
      />

      {/* Confirm Delete Modal */}
      <ConfirmModal
        isOpen={!!deleteTarget}
        title="Delete Custom Role?"
        description={
          deleteTarget && (deleteTarget.memberCount || 0) > 0
            ? `Are you sure you want to delete "${deleteTarget.name}"? ${deleteTarget.memberCount} active teammate(s) currently use this role and will fall back to default Agent permissions.`
            : `Are you sure you want to delete the "${deleteTarget?.name}" role?`
        }
        confirmText="Delete Role"
        cancelText="Cancel"
        variant="danger"
        isLoading={deleting}
        onConfirm={handleDelete}
        onClose={() => setDeleteTarget(null)}
      />
    </div>
  );
}
