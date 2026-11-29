"use client";

import React, { useEffect, useState } from "react";
import {
  CustomRole,
  membershipService,
  ModulePermissionSchema,
} from "@/services/membership.service";
import { toast } from "@/components/ui/toast";
import { togglePermissionWithDependencies } from "@/constants/permission-dependencies";
import { getActionErrorFeedback } from "@/lib/action-error";

interface CreateRoleModalProps {
  isOpen: boolean;
  tenantId: string;
  mode?: "create" | "edit" | "view";
  initialRole?: CustomRole | null;
  onClose: () => void;
  onSuccess: () => void;
}

type StructuredPermissionValue = {
  access: string;
  granted?: string[];
};

const isStructuredModule = (mod: ModulePermissionSchema) =>
  (mod.controlType && mod.controlType !== "CHECKBOX_LIST") ||
  (mod.permissions || []).length === 0;

const getDefaultModuleValue = (mod: ModulePermissionSchema) => {
  if (mod.key === "conversation_access") return "ASSIGNED_TO_THEIR_TEAMS_ONLY";
  if (mod.key === "copilot") return "OFF";
  if (mod.options && mod.options.length > 0) {
    return mod.options[0].value;
  }
  return "";
};

function normalizeStructuredValue(
  mod: ModulePermissionSchema,
  rawAccess?: string,
): string {
  const val = (rawAccess || "").toUpperCase();
  if (mod.key === "copilot") {
    if (val === "ALL" || val === "UNLIMITED_USAGE" || val === "UNLIMITED") {
      return "UNLIMITED_USAGE";
    }
    return "OFF";
  }
  if (mod.options && mod.options.some((o) => o.value === val)) {
    return val;
  }
  return getDefaultModuleValue(mod);
}

export function CreateRoleModal({
  isOpen,
  tenantId,
  mode = "create",
  initialRole = null,
  onClose,
  onSuccess,
}: CreateRoleModalProps) {
  const isViewMode = mode === "view";
  const isEditMode = mode === "edit";

  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [loading, setLoading] = useState(false);
  const [schemas, setSchemas] = useState<ModulePermissionSchema[]>([]);
  const [selectedPermissions, setSelectedPermissions] = useState<
    Record<string, boolean>
  >({});
  const [selectedModuleValues, setSelectedModuleValues] = useState<
    Record<string, string>
  >({});

  useEffect(() => {
    if (!isOpen) return;

    setName(initialRole?.name || "");
    setDescription(initialRole?.description || "");

    let cancelled = false;
    membershipService
      .getPermissionSchema()
      .then((data) => {
        if (cancelled) return;
        const validData = Array.isArray(data) ? data : [];
        setSchemas(validData);

        const initialMap: Record<string, boolean> = {};
        const initialModuleValues: Record<string, string> = {};
        const rolePerms = (initialRole?.permissions || {}) as Record<
          string,
          { access?: string; granted?: string[] }
        >;

        validData.forEach((mod) => {
          const modEntry = rolePerms[mod.key];
          if (isStructuredModule(mod)) {
            initialModuleValues[mod.key] = initialRole
              ? normalizeStructuredValue(mod, modEntry?.access)
              : getDefaultModuleValue(mod);
            return;
          }

          const perms = mod.permissions || [];
          if (!initialRole) {
            perms.forEach((perm) => {
              initialMap[perm.key] = true;
            });
            return;
          }

          const access = (modEntry?.access || "NONE").toUpperCase();
          if (access === "ALL") {
            perms.forEach((perm) => {
              initialMap[perm.key] = true;
            });
          } else if (access === "SOME") {
            const grantedSet = new Set(modEntry?.granted || []);
            perms.forEach((perm) => {
              initialMap[perm.key] = grantedSet.has(perm.key);
            });
          } else {
            perms.forEach((perm) => {
              initialMap[perm.key] = false;
            });
          }
        });

        setSelectedPermissions(initialMap);
        setSelectedModuleValues(initialModuleValues);
      })
      .catch((err) => {
        console.error("Failed to load permission schema:", err);
      });

    return () => {
      cancelled = true;
    };
  }, [isOpen, initialRole, mode]);

  if (!isOpen) return null;

  const togglePermission = (key: string) => {
    if (isViewMode) return;
    setSelectedPermissions((prev) =>
      togglePermissionWithDependencies(prev, key),
    );
  };

  const handleSelectAll = () => {
    if (isViewMode) return;
    const allMap: Record<string, boolean> = {};
    schemas.forEach((mod) => {
      (mod.permissions || []).forEach((perm) => {
        allMap[perm.key] = true;
      });
    });
    setSelectedPermissions(allMap);
  };

  const handleDeselectAll = () => {
    if (isViewMode) return;
    setSelectedPermissions({});
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (isViewMode) {
      onClose();
      return;
    }
    if (!name.trim()) {
      toast.error("Please enter a role name");
      return;
    }

    try {
      setLoading(true);

      const permissionsJson: Record<string, StructuredPermissionValue> = {};
      schemas.forEach((mod) => {
        const perms = mod.permissions || [];
        if (isStructuredModule(mod)) {
          permissionsJson[mod.key] = {
            access: selectedModuleValues[mod.key] || getDefaultModuleValue(mod),
          };
          return;
        }

        const grantedKeys = perms
          .filter((p) => selectedPermissions[p.key])
          .map((p) => p.key);

        if (grantedKeys.length === perms.length && perms.length > 0) {
          permissionsJson[mod.key] = { access: "ALL" };
        } else if (grantedKeys.length === 0) {
          permissionsJson[mod.key] = { access: "NONE" };
        } else {
          permissionsJson[mod.key] = {
            access: "SOME",
            granted: grantedKeys,
          };
        }
      });

      if (isEditMode && initialRole?.id) {
        await membershipService.updateCustomRole(initialRole.id, {
          name: name.trim(),
          description: description.trim(),
          permissions: permissionsJson,
        });
        toast.success("Updated custom role and synced member permissions!");
      } else {
        await membershipService.createCustomRole(tenantId, {
          name: name.trim(),
          description: description.trim(),
          permissions: permissionsJson,
        });
        toast.success("Created custom role successfully!");
      }

      onSuccess();
      onClose();
    } catch (err) {
      const fb = getActionErrorFeedback(
        err,
        isEditMode
          ? "Failed to update custom role"
          : "Failed to create custom role",
      );
      toast.error(fb.message);
    } finally {
      setLoading(false);
    }
  };

  const getStructuredModuleLabel = (mod: ModulePermissionSchema) => {
    const value = selectedModuleValues[mod.key] || getDefaultModuleValue(mod);
    const matchedOption = (mod.options || []).find((opt) => opt.value === value);
    return matchedOption?.label || value || "Not set";
  };

  const modalTitle = isViewMode
    ? `${initialRole?.name || "System Role"} Permissions`
    : isEditMode
      ? "Edit Custom Role"
      : "Create New Custom Role";

  const modalSubtitle = isViewMode
    ? "Standard system role permissions are read-only and managed by NexusHub."
    : isEditMode
      ? "Changes take effect immediately for all teammates assigned to this role."
      : "Define a custom role with tailored permissions";

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm select-none"
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="flex max-h-[85vh] w-full max-w-2xl flex-col space-y-4 rounded-2xl border border-white/10 bg-[#12131a] p-6 text-slate-100 shadow-2xl"
      >
        {/* Modal Header */}
        <div className="flex items-start justify-between border-b border-white/10 pb-3">
          <div>
            <div className="flex items-center gap-2">
              <h3 className="text-sm font-bold text-white">{modalTitle}</h3>
              {isViewMode && (
                <span className="rounded-md border border-white/10 bg-white/5 px-2 py-0.5 text-[10px] font-semibold text-slate-300">
                  System Default · Read-only
                </span>
              )}
            </div>
            <p className="mt-0.5 text-xs text-slate-400">{modalSubtitle}</p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="cursor-pointer rounded-lg p-1 text-slate-400 transition hover:bg-white/10 hover:text-white"
          >
            ✕
          </button>
        </div>

        {/* Modal Form Body */}
        <form
          onSubmit={handleSubmit}
          className="flex-1 space-y-4 overflow-y-auto pr-1"
        >
          {!isViewMode ? (
            <div className="grid grid-cols-1 gap-3">
              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-300">
                  Role Name *
                </label>
                <input
                  type="text"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  maxLength={100}
                  placeholder="e.g. Senior Support Agent"
                  className="w-full rounded-lg border border-white/10 bg-white/5 px-3 py-2 text-xs text-white placeholder-slate-500 focus:border-orange-500 focus:outline-none"
                  required
                />
              </div>

              <div>
                <label className="mb-1 block text-xs font-semibold text-slate-300">
                  Description
                </label>
                <input
                  type="text"
                  value={description}
                  onChange={(e) => setDescription(e.target.value)}
                  maxLength={300}
                  placeholder="Brief description of duties & responsibilities..."
                  className="w-full rounded-lg border border-white/10 bg-white/5 px-3 py-2 text-xs text-white placeholder-slate-500 focus:border-orange-500 focus:outline-none"
                />
              </div>
            </div>
          ) : (
            initialRole?.description && (
              <div className="rounded-xl border border-white/5 bg-white/[0.02] px-3.5 py-2.5 text-xs text-slate-300">
                {initialRole.description}
              </div>
            )
          )}

          {/* Permissions Matrix Header */}
          <div className={!isViewMode ? "border-t border-white/10 pt-2" : ""}>
            <div className="mb-2 flex items-center justify-between">
              <h4 className="text-xs font-bold text-white">
                Permission Matrix
              </h4>
              {!isViewMode && (
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={handleSelectAll}
                    className="cursor-pointer text-[11px] font-semibold text-orange-400 hover:underline"
                  >
                    Select All
                  </button>
                  <span className="text-slate-600">|</span>
                  <button
                    type="button"
                    onClick={handleDeselectAll}
                    className="cursor-pointer text-[11px] font-semibold text-slate-400 hover:underline"
                  >
                    Deselect All
                  </button>
                </div>
              )}
            </div>

            {/* Permissions by Module */}
            <div className="space-y-3">
              {schemas.map((mod) => {
                const perms = mod.permissions || [];
                const selectedCount = perms.filter(
                  (p) => selectedPermissions[p.key],
                ).length;
                const structuredModule = isStructuredModule(mod);
                return (
                  <div
                    key={mod.key}
                    className="space-y-2 rounded-xl border border-white/5 bg-white/[0.02] p-3"
                  >
                    <div className="flex items-center justify-between">
                      <h5 className="text-xs font-semibold text-white">
                        {mod.name}
                      </h5>
                      <span className="text-[10px] text-slate-400">
                        {structuredModule
                          ? getStructuredModuleLabel(mod)
                          : `${selectedCount}/${perms.length} granted`}
                      </span>
                    </div>
                    {structuredModule ? (
                      <div className="space-y-2">
                        {mod.description && (
                          <p className="text-[11px] text-slate-400">
                            {mod.description}
                          </p>
                        )}
                        <select
                          disabled={isViewMode}
                          value={
                            selectedModuleValues[mod.key] ||
                            getDefaultModuleValue(mod)
                          }
                          onChange={(e) =>
                            setSelectedModuleValues((prev) => ({
                              ...prev,
                              [mod.key]: e.target.value,
                            }))
                          }
                          className="w-full rounded-lg border border-white/10 bg-[#0f1117] px-3 py-2 text-xs text-white outline-none focus:border-orange-500 disabled:cursor-default disabled:opacity-75"
                        >
                          {(mod.options || []).map((opt) => (
                            <option key={opt.value} value={opt.value}>
                              {opt.label}
                            </option>
                          ))}
                        </select>
                      </div>
                    ) : (
                      <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
                        {perms.map((perm) => {
                          const checked = !!selectedPermissions[perm.key];
                          return (
                            <button
                              key={perm.key}
                              type="button"
                              disabled={isViewMode}
                              onClick={() => togglePermission(perm.key)}
                              className={`flex items-start gap-2.5 rounded-lg border p-2 text-left transition ${
                                checked
                                  ? "border-white/10 bg-white/[0.04]"
                                  : "border-white/5 bg-white/[0.015] opacity-75"
                              } ${
                                isViewMode
                                  ? "cursor-default"
                                  : "cursor-pointer hover:bg-white/[0.06]"
                              }`}
                            >
                              <span
                                className={`mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded border transition ${
                                  checked
                                    ? "border-orange-500 bg-orange-500 text-white"
                                    : "border-white/20 bg-white/[0.04]"
                                }`}
                              >
                                {checked && (
                                  <svg
                                    viewBox="0 0 16 16"
                                    fill="none"
                                    stroke="currentColor"
                                    strokeWidth={2.5}
                                    className="h-3 w-3"
                                  >
                                    <path
                                      strokeLinecap="round"
                                      strokeLinejoin="round"
                                      d="M3.5 8.5l3 3 6-6.5"
                                    />
                                  </svg>
                                )}
                              </span>
                              <div>
                                <div className="text-[11px] font-medium text-slate-200">
                                  {perm.label}
                                </div>
                                {perm.category && (
                                  <div className="text-[10px] leading-tight text-slate-500">
                                    {perm.category}
                                  </div>
                                )}
                              </div>
                            </button>
                          );
                        })}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          {/* Modal Footer Actions */}
          <div className="flex items-center justify-end gap-2.5 border-t border-white/10 pt-3">
            <button
              type="button"
              onClick={onClose}
              className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-slate-300 transition hover:bg-white/10"
            >
              {isViewMode ? "Close" : "Cancel"}
            </button>
            {!isViewMode && (
              <button
                type="submit"
                disabled={loading}
                className="flex cursor-pointer items-center gap-2 rounded-lg bg-orange-600 px-4 py-2 text-xs font-bold text-white shadow transition hover:bg-orange-500 disabled:opacity-50"
              >
                {loading && (
                  <div className="h-3 w-3 animate-spin rounded-full border-2 border-white border-t-transparent" />
                )}
                <span>
                  {loading
                    ? isEditMode
                      ? "Saving..."
                      : "Creating..."
                    : isEditMode
                      ? "Save Changes"
                      : "Create Custom Role"}
                </span>
              </button>
            )}
          </div>
        </form>
      </div>
    </div>
  );
}
