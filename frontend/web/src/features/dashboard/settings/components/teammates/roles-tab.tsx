"use client";

import { useEffect, useState } from "react";
import { membershipService, CustomRole } from "@/services/membership.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { CreateRoleModal } from "./create-role-modal";
import { ConfirmModal } from "@/components/ui/confirm-modal";

export function RolesTab() {
  const [allRoles, setAllRoles] = useState<CustomRole[]>([]);
  const [loading, setLoading] = useState(true);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<CustomRole | null>(null);

  const tenantId =
    (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") : null) ||
    useAuthStore.getState().user?.lastActiveTenantId ||
    "";

  const fetchRoles = async () => {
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
  };

  useEffect(() => {
    void (async () => {
      await fetchRoles();
    })();
  }, [tenantId]);

  const handleDelete = async () => {
    if (!deleteTarget) return;
    try {
      await membershipService.deleteCustomRole(deleteTarget.id);
      setAllRoles((prev) => prev.filter((r) => r.id !== deleteTarget.id));
      toast.success("Deleted custom role successfully!");
      setDeleteTarget(null);
    } catch (err) {
      console.error("Failed to delete role:", err);
      toast.error("Failed to delete custom role.");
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
  const customRolesList = dedupeRoles(allRoles.filter((r) => !isSystemRole(r)));

  return (
    <div className="space-y-6">
      {/* Top Banner & Header */}
      <div className="flex items-center justify-between">
        <div>
          <h3 className="text-base font-bold text-white">Workspace Roles & Permissions</h3>
          <p className="text-xs text-slate-400">Manage standard system roles and create tailored custom roles for your team</p>
        </div>
        <button
          type="button"
          onClick={() => setIsCreateOpen(true)}
          className="rounded-lg bg-orange-600 px-4 py-2 text-xs font-bold text-white hover:bg-orange-500 transition shadow flex items-center gap-1.5"
        >
          <span>+</span>
          <span>Create custom role</span>
        </button>
      </div>

      {/* Standard Roles Section */}
      <div className="space-y-3">
        <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400">Standard System Roles</h4>
        {loading ? (
          <div className="flex h-20 items-center justify-center text-xs text-slate-400">
            <div className="flex items-center gap-2">
              <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
              <span>Loading system roles...</span>
            </div>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
            {systemRoles.map((role) => (
              <div key={role.id} className="rounded-xl border border-white/5 bg-[#0e0f15] p-4 flex flex-col justify-between space-y-3">
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <h5 className="text-xs font-bold text-white">{role.name}</h5>
                    <span className="rounded-md bg-white/5 border border-white/10 px-2 py-0.5 text-[9px] font-semibold text-slate-400">
                      System Default
                    </span>
                  </div>
                  <p className="text-[11px] text-slate-400 leading-relaxed">{role.description || "System default role"}</p>
                </div>
                <div className="text-[10px] text-slate-500 border-t border-white/5 pt-2">
                  {role.memberCount || 0} teammate(s) assigned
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
          <div className="rounded-xl border border-dashed border-white/10 bg-[#0e0f15] p-8 text-center space-y-2">
            <div className="text-xs font-semibold text-slate-300">No custom roles created yet</div>
            <p className="text-[11px] text-slate-500">Create custom roles to assign specific permission sets to your teammates.</p>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            {customRolesList.map((role) => (
              <div
                key={role.id}
                className="flex items-start justify-between rounded-xl border border-white/5 bg-[#0e0f15] p-4 hover:border-white/10 transition"
              >
                <div className="space-y-1">
                  <div className="flex items-center gap-2">
                    <h5 className="text-xs font-bold text-white">{role.name}</h5>
                    <span className="rounded-md bg-indigo-500/10 border border-indigo-500/20 px-2 py-0.5 text-[9px] font-bold text-indigo-400">
                      CUSTOM
                    </span>
                  </div>
                  <p className="text-[11px] text-slate-400 leading-relaxed">
                    {role.description || "No description provided."}
                  </p>
                  <div className="text-[10px] text-slate-500 pt-1">
                    {role.memberCount || 0} teammate(s) assigned
                  </div>
                </div>

                <button
                  type="button"
                  onClick={() => setDeleteTarget(role)}
                  className="rounded-lg border border-red-500/20 bg-red-500/10 px-3 py-1.5 text-[11px] font-semibold text-red-400 hover:bg-red-500/20 transition ml-3 shrink-0"
                >
                  Delete
                </button>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Create Role Modal */}
      <CreateRoleModal
        isOpen={isCreateOpen}
        tenantId={tenantId}
        onClose={() => setIsCreateOpen(false)}
        onSuccess={fetchRoles}
      />

      {/* Confirm Delete Modal */}
      <ConfirmModal
        isOpen={!!deleteTarget}
        title="Delete Custom Role?"
        description={`Are you sure you want to delete the "${deleteTarget?.name}" role?`}
        confirmText="Delete Role"
        cancelText="Cancel"
        variant="danger"
        onConfirm={handleDelete}
        onClose={() => setDeleteTarget(null)}
      />
    </div>
  );
}
