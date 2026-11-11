"use client";

import React, { useEffect, useState } from "react";
import { membershipService, ModulePermissionSchema } from "@/services/membership.service";
import { toast } from "@/components/ui/toast";
import { togglePermissionWithDependencies } from "@/constants/permission-dependencies";

interface CreateRoleModalProps {
  isOpen: boolean;
  tenantId: string;
  onClose: () => void;
  onSuccess: () => void;
}

export function CreateRoleModal({ isOpen, tenantId, onClose, onSuccess }: CreateRoleModalProps) {
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [loading, setLoading] = useState(false);
  const [schemas, setSchemas] = useState<ModulePermissionSchema[]>([]);
  const [selectedPermissions, setSelectedPermissions] = useState<Record<string, boolean>>({});
  const [selectedModuleValues, setSelectedModuleValues] = useState<Record<string, string>>({});

  const isStructuredModule = (mod: ModulePermissionSchema) =>
    (mod.controlType && mod.controlType !== "CHECKBOX_LIST") || (mod.permissions || []).length === 0;

  const getDefaultModuleValue = (mod: ModulePermissionSchema) => {
    if (mod.options && mod.options.length > 0) {
      return mod.options[0].value;
    }
    if (mod.key === "conversation_access") return "ALL_CONVERSATIONS";
    if (mod.key === "copilot") return "OFF";
    return "";
  };

  type StructuredPermissionValue = {
    access: string;
    granted?: string[];
  };

  useEffect(() => {
    if (isOpen) {
      membershipService.getPermissionSchema().then((data) => {
        const validData = Array.isArray(data) ? data : [];
        setSchemas(validData);

        // Pre-select basic permissions
        const initialMap: Record<string, boolean> = {};
        const initialModuleValues: Record<string, string> = {};
        validData.forEach((mod) => {
          if (isStructuredModule(mod)) {
            initialModuleValues[mod.key] = getDefaultModuleValue(mod);
          }
          (mod.permissions || []).forEach((perm) => {
            initialMap[perm.key] = true;
          });
        });
        setSelectedPermissions(initialMap);
        setSelectedModuleValues(initialModuleValues);
      }).catch(err => {
        console.error("Failed to load permission schema:", err);
      });
    }
  }, [isOpen]);

  if (!isOpen) return null;

  const togglePermission = (key: string) => {
    setSelectedPermissions((prev) => togglePermissionWithDependencies(prev, key));
  };

  const handleSelectAll = () => {
    const allMap: Record<string, boolean> = {};
    schemas.forEach((mod) => {
      (mod.permissions || []).forEach((perm) => {
        allMap[perm.key] = true;
      });
    });
    setSelectedPermissions(allMap);
  };

  const handleDeselectAll = () => {
    setSelectedPermissions({});
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) {
      toast.error("Please enter a role name");
      return;
    }

    try {
      setLoading(true);

      // Build structured permissions JSON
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

      await membershipService.createCustomRole(tenantId, {
        name: name.trim(),
        description: description.trim(),
        permissions: permissionsJson,
      });

      toast.success("Created custom role successfully!");
      onSuccess();
      onClose();
    } catch (err) {
      console.error("Failed to create role:", err);
      toast.error("Failed to create custom role");
    } finally {
      setLoading(false);
    }
  };

  const getStructuredModuleLabel = (mod: ModulePermissionSchema) => {
    const value = selectedModuleValues[mod.key] || getDefaultModuleValue(mod);
    const matchedOption = (mod.options || []).find((opt) => opt.value === value);
    return matchedOption?.label || value || "Not set";
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 animate-in fade-in select-none">
      <div className="w-full max-w-2xl rounded-2xl border border-white/10 bg-[#12131a] p-6 shadow-2xl space-y-4 text-slate-100 max-h-[85vh] flex flex-col">
        {/* Modal Header */}
        <div className="flex items-center justify-between border-b border-white/10 pb-3">
          <div>
            <h3 className="text-sm font-bold text-white">Create New Custom Role</h3>
            <p className="text-xs text-slate-400">Define a custom role with tailored permissions</p>
          </div>
          <button type="button" onClick={onClose} className="text-slate-400 hover:text-white transition">✕</button>
        </div>

        {/* Modal Form Body */}
        <form onSubmit={handleSubmit} className="space-y-4 overflow-y-auto pr-1 flex-1">
          <div className="grid grid-cols-1 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Role Name *</label>
              <input
                type="text"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="e.g. Senior Support Agent"
                className="w-full rounded-lg border border-white/10 bg-white/5 px-3 py-2 text-xs text-white placeholder-slate-500 focus:border-orange-500 focus:outline-none"
                required
              />
            </div>

            <div>
              <label className="block text-xs font-semibold text-slate-300 mb-1">Description</label>
              <input
                type="text"
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Brief description of duties & responsibilities..."
                className="w-full rounded-lg border border-white/10 bg-white/5 px-3 py-2 text-xs text-white placeholder-slate-500 focus:border-orange-500 focus:outline-none"
              />
            </div>
          </div>

          {/* Permissions Matrix Header */}
          <div className="pt-2 border-t border-white/10">
            <div className="flex items-center justify-between mb-2">
              <h4 className="text-xs font-bold text-white">Permission Matrix</h4>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={handleSelectAll}
                  className="text-[11px] font-semibold text-orange-400 hover:underline"
                >
                  Select All
                </button>
                <span className="text-slate-600">|</span>
                <button
                  type="button"
                  onClick={handleDeselectAll}
                  className="text-[11px] font-semibold text-slate-400 hover:underline"
                >
                  Deselect All
                </button>
              </div>
            </div>

            {/* Permissions Checkboxes by Module */}
            <div className="space-y-3">
              {schemas.map((mod) => {
                const perms = mod.permissions || [];
                const selectedCount = perms.filter((p) => selectedPermissions[p.key]).length;
                const structuredModule = isStructuredModule(mod);
                return (
                  <div key={mod.key} className="rounded-xl border border-white/5 bg-white/[0.02] p-3 space-y-2">
                    <div className="flex items-center justify-between">
                      <h5 className="text-xs font-semibold text-orange-300">{mod.name}</h5>
                      <span className="text-[10px] text-slate-500">
                        {structuredModule ? getStructuredModuleLabel(mod) : `${selectedCount}/${perms.length} granted`}
                      </span>
                    </div>
                    {structuredModule ? (
                      <div className="space-y-2">
                        <p className="text-[11px] text-slate-400">{mod.description || "Choose a value for this permission."}</p>
                        <select
                          value={selectedModuleValues[mod.key] || getDefaultModuleValue(mod)}
                          onChange={(e) =>
                            setSelectedModuleValues((prev) => ({
                              ...prev,
                              [mod.key]: e.target.value,
                            }))
                          }
                          className="w-full rounded-lg border border-white/10 bg-[#0f1117] px-3 py-2 text-xs text-white outline-none focus:border-orange-500"
                        >
                          {(mod.options || []).map((opt) => (
                            <option key={opt.value} value={opt.value}>
                              {opt.label}
                            </option>
                          ))}
                        </select>
                      </div>
                    ) : (
                      <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
                        {perms.map((perm) => (
                          <label
                            key={perm.key}
                            className="flex items-start gap-2 rounded-lg border border-white/5 bg-white/[0.02] p-2 hover:bg-white/5 cursor-pointer transition"
                          >
                            <input
                              type="checkbox"
                              checked={!!selectedPermissions[perm.key]}
                              onChange={() => togglePermission(perm.key)}
                              className="mt-0.5 rounded border-white/20 bg-slate-800 text-orange-500 focus:ring-0 focus:ring-offset-0"
                            />
                            <div>
                              <div className="text-[11px] font-medium text-slate-200">{perm.label}</div>
                              {perm.category && (
                                <div className="text-[10px] text-slate-500 leading-tight">{perm.category}</div>
                              )}
                            </div>
                          </label>
                        ))}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          {/* Modal Footer Actions */}
          <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-white/10">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-slate-300 hover:bg-white/10 transition"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={loading}
              className="rounded-lg bg-orange-600 px-4 py-2 text-xs font-bold text-white hover:bg-orange-500 transition shadow disabled:opacity-50 flex items-center gap-2"
            >
              {loading && <div className="h-3 w-3 animate-spin rounded-full border-2 border-white border-t-transparent" />}
              <span>{loading ? "Creating..." : "Create Custom Role"}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
