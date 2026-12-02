"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { InboxDropdown } from "./inbox-dropdown";
import {
  InvitationRequest,
  ModulePermissionSchema,
  PermissionItem,
  CustomRole,
  membershipService,
} from "@/services/membership.service";
import { useAuthStore } from "@/stores/auth-store";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";
import { LockOutlined } from "@ant-design/icons";
import { PERMISSIONS } from "@/constants/permission-keys";
import { togglePermissionWithDependencies } from "@/constants/permission-dependencies";
import { toast } from "@/components/ui/toast";
import { getActionErrorFeedback } from "@/lib/action-error";

export function InviteTeammatePage() {
  const router = useRouter();
  const plan = useSubscriptionEntitlements();
  const [step, setStep] = useState<"INVITE" | "PERMISSIONS">("INVITE");

  // Form State: Multi-email tags
  const [emailList, setEmailList] = useState<string[]>([]);
  const [emailInput, setEmailInput] = useState("");
  const [emailError, setEmailError] = useState<string | null>(null);

  const [primaryInboxes, setPrimaryInboxes] = useState<string[]>([]);
  const [secondaryInboxes, setSecondaryInboxes] = useState<string[]>([]);
  const [seatType, setSeatType] = useState<"FULL_SEAT" | "LITE_SEAT">("FULL_SEAT");
  const [role, setRole] = useState<"OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM">("CUSTOM");
  const [customRoles, setCustomRoles] = useState<CustomRole[]>([]);
  const [customRoleId, setCustomRoleId] = useState<string>("");

  // Selected Permissions: Map of permissionKey -> boolean
  const [selectedPermissions, setSelectedPermissions] = useState<Record<string, boolean>>({});
  const [selectedModuleValues, setSelectedModuleValues] = useState<Record<string, string>>({});
  // Accordion Expand State: Map of moduleKey -> boolean
  const [expandedModules, setExpandedModules] = useState<Record<string, boolean>>({});
  // Schema State
  const [schemas, setSchemas] = useState<ModulePermissionSchema[]>([]);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [activeAgentCount, setActiveAgentCount] = useState(0);
  const [isLoadingAgentUsage, setIsLoadingAgentUsage] = useState(true);
  const [agentUsageError, setAgentUsageError] = useState<string | null>(null);
  const [agentUsageRefreshKey, setAgentUsageRefreshKey] = useState(0);
  const [formError, setFormError] = useState<string | null>(null);

  type StructuredPermissionValue = {
    access: string;
    granted?: string[];
  };

  const isStructuredModule = (mod: ModulePermissionSchema) =>
    (mod.controlType && mod.controlType !== "CHECKBOX_LIST") || (mod.permissions || []).length === 0;

  const getDefaultModuleValue = (mod: ModulePermissionSchema) => {
    if (mod.options && mod.options.length > 0) {
      return mod.options[0].value;
    }
    if (mod.key === "conversation_access") return "ASSIGNED_TO_THEIR_TEAMS_ONLY";
    if (mod.key === "copilot") return "OFF";
    return "";
  };

  const getModuleValueLabel = (mod: ModulePermissionSchema, value?: string) => {
    const currentValue = value || getDefaultModuleValue(mod);
    const matched = (mod.options || []).find((opt) => opt.value === currentValue);
    return matched?.label || currentValue || "Not set";
  };

  // Kiểm tra quyền của người dùng hiện tại trong Workspace: Chỉ OWNER và ADMIN mới được truy cập trang mời
  const { can, isLoading: permissionsLoading } = usePermissions();
  const canInvite = can(PERMISSIONS.settings.teammates);

  const agentLimit = plan.quotaLimit("MAX_AGENTS");
  const planCheckSettled = !plan.loading && !isLoadingAgentUsage;
  const planCheckError = plan.error || agentUsageError;
  const planUsageReady = planCheckSettled && !planCheckError;
  const hasAgentCapacity = planUsageReady
    && plan.canAddWithinQuota("MAX_AGENTS", activeAgentCount);

  useEffect(() => {
    if (permissionsLoading) return;
    if (!canInvite) {
      router.replace("/dashboard/settings?tab=teammates");
      return;
    }

    const activeTenantId = useAuthStore.getState().user?.lastActiveTenantId || "";
    if (activeTenantId) {
      membershipService.getCustomRoles(activeTenantId).then((roles) => {
        setCustomRoles(roles || []);
      }).catch(err => console.error("Failed to load custom roles:", err));
    }

    membershipService.getPermissionSchema().then((data) => {
      const validData = Array.isArray(data) ? data : [];
      setSchemas(validData);

      // Default: Expand first 4 modules, collapse rest
      const initialExpand: Record<string, boolean> = {};
      const initialSelected: Record<string, boolean> = {};
      const initialModuleValues: Record<string, string> = {};

      validData.forEach((mod, idx) => {
        if (!mod) return;
        initialExpand[mod.key] = idx < 4;
        if (isStructuredModule(mod)) {
          initialModuleValues[mod.key] = getDefaultModuleValue(mod);
        }
        (mod.permissions || []).forEach((p) => {
          initialSelected[p.key] = true;
        });
      });

      setExpandedModules(initialExpand);
      setSelectedPermissions(initialSelected);
      setSelectedModuleValues(initialModuleValues);
    });
  }, [canInvite, permissionsLoading, router]);

  useEffect(() => {
    const tenantId =
      (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") : null) ||
      useAuthStore.getState().user?.lastActiveTenantId ||
      "";
    let cancelled = false;
    const timer = window.setTimeout(() => {
      if (!tenantId) {
        setIsLoadingAgentUsage(false);
        return;
      }
      setIsLoadingAgentUsage(true);
      setAgentUsageError(null);
      membershipService
        .getTeammates(tenantId, { status: "ACTIVE", limit: 10000 })
        .then((members) => {
          if (!cancelled) setActiveAgentCount(Array.isArray(members) ? members.length : 0);
        })
        .catch((error) => {
          console.error("Failed to load active teammate usage:", error);
          if (!cancelled) {
            setAgentUsageError("Active teammate usage could not be loaded. Try the plan check again.");
            toast.error("Could not check the teammate limit. Refresh and try again.");
          }
        })
        .finally(() => {
          if (!cancelled) setIsLoadingAgentUsage(false);
        });
    }, 0);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [agentUsageRefreshKey]);

  const isValidEmail = (value: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);

  // Multi-email tag helper handlers — returns any invalid tokens so user can fix them in place
  const addEmailsFromText = (text: string): string => {
    const rawEmails = text
      .split(/[\s,\n\t]+/)
      .map((e) => e.trim().toLowerCase())
      .filter((e) => e.length > 0);
    const invalid = rawEmails.filter((e) => !isValidEmail(e));
    const validNew = Array.from(
      new Set(rawEmails.filter((e) => isValidEmail(e) && !emailList.includes(e))),
    );

    if (validNew.length > 0) {
      setEmailList((prev) => [...prev, ...validNew]);
    }
    if (invalid.length > 0) {
      setEmailError(
        `Invalid email address: ${invalid.join(", ")}. Please use a valid format like name@company.com.`,
      );
      return invalid.join(", ");
    }
    setEmailError(null);
    return "";
  };

  const handleKeyDownEmail = (e: React.KeyboardEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    if (e.key === "Enter" || e.key === "," || e.key === " " || e.key === "Tab") {
      e.preventDefault();
      if (emailInput.trim()) {
        const remaining = addEmailsFromText(emailInput);
        setEmailInput(remaining);
      }
    } else if (e.key === "Backspace" && !emailInput && emailList.length > 0) {
      setEmailList((prev) => prev.slice(0, -1));
      setEmailError(null);
    }
  };

  const handlePasteEmail = (e: React.ClipboardEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    e.preventDefault();
    const pastedText = e.clipboardData.getData("text");
    if (pastedText) {
      const remaining = addEmailsFromText(pastedText);
      setEmailInput(remaining);
    }
  };

  const removeEmailChip = (targetIndex: number) => {
    setEmailList((prev) => prev.filter((_, idx) => idx !== targetIndex));
  };

  const getAllEmailsToInvite = (): string[] => {
    const list = emailList.filter(isValidEmail);
    const pending = emailInput.trim().toLowerCase();
    if (pending && isValidEmail(pending) && !list.includes(pending)) {
      list.push(pending);
    }
    return list;
  };

  const handleCancel = () => {
    router.push("/dashboard/settings?tab=teammates");
  };

  const toggleModuleExpand = (moduleKey: string) => {
    setExpandedModules((prev) => ({
      ...prev,
      [moduleKey]: !prev[moduleKey],
    }));
  };

  const switchToCustomPermissions = () => {
    if (customRoleId) setCustomRoleId("");
    if (role !== "CUSTOM") setRole("CUSTOM");
  };

  const handleTogglePermission = (permKey: string) => {
    if (seatType === "LITE_SEAT") {
      const permItem = schemas.flatMap((m) => m.permissions || []).find((p) => p.key === permKey);
      if (!permItem?.liteAllowed) return;
    }
    switchToCustomPermissions();
    setSelectedPermissions((prev) => togglePermissionWithDependencies(prev, permKey));
  };

  const handleSelectModuleOption = (moduleKey: string, value: string) => {
    if (seatType === "LITE_SEAT" && moduleKey === "copilot") return;
    switchToCustomPermissions();
    setSelectedModuleValues((prev) => ({
      ...prev,
      [moduleKey]: value,
    }));
  };

  const handleSelectAllModule = (moduleKey: string, targetChecked: boolean) => {
    const mod = schemas.find((m) => m?.key === moduleKey);
    if (!mod || !Array.isArray(mod.permissions)) return;
    const permissions = mod.permissions;

    switchToCustomPermissions();
    setSelectedPermissions((prev) => {
      const updated = { ...prev };
      permissions.forEach((p) => {
        if (seatType === "LITE_SEAT" && !p.liteAllowed) {
          updated[p.key] = false;
        } else {
          updated[p.key] = targetChecked;
        }
      });
      return updated;
    });
  };

  const handleAllowAll = () => {
    switchToCustomPermissions();
    const updated: Record<string, boolean> = {};
    const updatedModules: Record<string, string> = {};
    (schemas || []).forEach((mod) => {
      if (isStructuredModule(mod)) {
        if (mod.key === "copilot") updatedModules[mod.key] = "UNLIMITED_USAGE";
        else if (mod.key === "conversation_access") updatedModules[mod.key] = "ALL_CONVERSATIONS";
      }
      (mod?.permissions || []).forEach((p) => {
        updated[p.key] = true;
      });
    });
    setSelectedPermissions(updated);
    if (Object.keys(updatedModules).length > 0) {
      setSelectedModuleValues((prev) => ({ ...prev, ...updatedModules }));
    }
  };

  const handleSeatTypeChange = (newSeatType: "FULL_SEAT" | "LITE_SEAT") => {
    setSeatType(newSeatType);
    if (newSeatType === "LITE_SEAT") {
      const restrictedPermissions: Record<string, boolean> = {};
      (schemas || []).forEach((mod) => {
        (mod?.permissions || []).forEach((p) => {
          restrictedPermissions[p.key] = Boolean(p.liteAllowed);
        });
      });

      setSelectedPermissions(restrictedPermissions);
      setSelectedModuleValues((prev) => ({
        ...prev,
        copilot: "OFF",
      }));
      setCustomRoleId("");
      setRole("CUSTOM");
    } else {
      handleAllowAll();
    }
  };

  const handleRoleChange = (newRole: "OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM") => {
    setRole(newRole);

    if (newRole === "OWNER") {
      // Owner: Toàn quyền hệ thống
      handleAllowAll();
    } else if (newRole === "ADMIN") {
      // Admin: Quản trị hệ thống (trừ Billing & Xóa Workspace)
      const perms: Record<string, boolean> = {};
      (schemas || []).forEach((mod) => {
        (mod?.permissions || []).forEach((p) => {
          perms[p.key] = !p.key.includes("billing") && !p.key.includes("delete_workspace");
        });
      });
      setSelectedPermissions(perms);
    } else if (newRole === "AGENT") {
      // Agent: Tập trung xử lý cuộc chat & xem Contact
      const perms: Record<string, boolean> = {};
      (schemas || []).forEach((mod) => {
        (mod?.permissions || []).forEach((p) => {
          const isAgentPerm = p.key.includes("read") || p.key.includes("reply") || p.key.includes("conversation") || p.key.includes("contact");
          perms[p.key] = isAgentPerm;
        });
      });
      setSelectedPermissions(perms);
    } else if (newRole === "MEMBER") {
      // Member: Quyền xem cơ bản (Read-only)
      const perms: Record<string, boolean> = {};
      (schemas || []).forEach((mod) => {
        (mod?.permissions || []).forEach((p) => {
          perms[p.key] = p.readOnly ?? (p.key.includes("read") || p.key.includes("view"));
        });
      });
      setSelectedPermissions(perms);
    }
  };

  const getModuleBadgeStatus = (mod: ModulePermissionSchema): "ALL" | "SOME" | "NONE" => {
    if (!mod || !Array.isArray(mod.permissions) || mod.permissions.length === 0) return "NONE";
    const keys = mod.permissions.map((p) => p.key);
    const selectedCount = keys.filter((k) => selectedPermissions[k]).length;

    if (selectedCount === keys.length) return "ALL";
    if (selectedCount === 0) return "NONE";
    return "SOME";
  };

  const handleSendInvite = async () => {
    const allEmails = getAllEmailsToInvite();
    if (allEmails.length === 0) return;
    if (!hasAgentCapacity) {
      const message = planCheckError
        ? planCheckError
        : "Your workspace has reached its active teammate limit. Review your plan to invite more people.";
      setFormError(message);
      toast.warning(message);
      return;
    }
    setFormError(null);
    setIsSubmitting(true);

    try {
      // Build structured custom permissions JSON
      const customPermsPayload: Record<string, StructuredPermissionValue> = {};
      schemas.forEach((mod) => {
        const grantedKeys = (mod.permissions || [])
          .map((p) => p.key)
          .filter((k) => selectedPermissions[k]);

        if (isStructuredModule(mod)) {
          customPermsPayload[mod.key] = {
            access: selectedModuleValues[mod.key] || getDefaultModuleValue(mod),
          };
          return;
        }

        const status = getModuleBadgeStatus(mod);
        customPermsPayload[mod.key] = {
          access: status,
          granted: grantedKeys,
        };
      });

      const invitation: InvitationRequest = {
        tenantId: useAuthStore.getState().user?.lastActiveTenantId || "",
        invitedBy: useAuthStore.getState().user?.id || "",
        email: allEmails[0],
        emails: allEmails,
        primaryInbox: primaryInboxes[0],
        secondaryInbox: secondaryInboxes[0],
        nameInvited: useAuthStore.getState().user?.name || "",
        seatType,
        role,
        customRoleId: customRoleId || undefined,
        // A selected role remains the source of truth. Only the explicit
        // Custom Permissions option creates a per-member override.
        customPermissions: customRoleId ? undefined : customPermsPayload,
        overrideRolePermissions: !customRoleId,
      };

      await membershipService.sendInvitation(invitation);
      toast.success(
        `Invitation${allEmails.length > 1 ? "s" : ""} sent successfully.`,
      );
      router.push("/dashboard/settings?tab=teammates");
    } catch (err) {
      console.error("Failed to send invitation:", err);
      const feedback = getActionErrorFeedback(err, "Could not send the invitation. Try again.");
      const message = feedback.planLimitReached
        ? "Your workspace has reached its active teammate limit. Review your plan to invite more people."
        : feedback.message;
      setFormError(message);
      toast.error(message);
    } finally {
      setIsSubmitting(false);
    }
  };

  const allEmails = getAllEmailsToInvite();

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d] text-white">
      {/* Header Breadcrumb */}
      <div className="flex h-14 shrink-0 items-center justify-between border-b border-white/5 bg-[#0d0e12]/60 px-6 backdrop-blur-md">
        <div className="flex items-center gap-2 text-[14px] font-medium">
          <button
            type="button"
            onClick={handleCancel}
            className="cursor-pointer text-slate-400 transition hover:text-white"
          >
            All teammates
          </button>
          <span className="text-slate-600">›</span>
          {step === "PERMISSIONS" ? (
            <button
              type="button"
              onClick={() => setStep("INVITE")}
              className="cursor-pointer text-slate-400 transition hover:text-white"
            >
              Invite teammates
            </button>
          ) : (
            <span className="font-semibold text-white">Invite teammates</span>
          )}
          {step === "PERMISSIONS" && (
            <>
              <span className="text-slate-600">›</span>
              <span className="font-semibold text-orange-400">Set permissions</span>
            </>
          )}
        </div>

        <div className="flex items-center gap-3">
          {step === "PERMISSIONS" && (
            <button
              type="button"
              onClick={() => setStep("INVITE")}
              className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-4 py-1.5 text-sm font-medium text-slate-300 transition hover:bg-white/10 hover:text-white"
            >
              Back
            </button>
          )}
          <button
            type="button"
            onClick={handleCancel}
            className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-4 py-1.5 text-sm font-medium text-slate-300 transition hover:bg-white/10 hover:text-white"
          >
            Cancel
          </button>

          {step === "INVITE" ? (
            <button
              type="button"
              onClick={() => {
                if (planCheckError) {
                  if (plan.error) void plan.refresh();
                  if (agentUsageError) setAgentUsageRefreshKey((current) => current + 1);
                  return;
                }
                if (!hasAgentCapacity) {
                  window.dispatchEvent(
                    new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
                      detail: { requirementKey: "MAX_AGENTS" },
                    }),
                  );
                  return;
                }
                if (emailInput.trim()) {
                  const remaining = addEmailsFromText(emailInput);
                  setEmailInput(remaining);
                  if (remaining) return;
                }
                setStep("PERMISSIONS");
              }}
              disabled={!planCheckSettled || (!planCheckError && hasAgentCapacity && allEmails.length === 0)}
              className={[
                "inline-flex items-center gap-1.5 rounded-lg px-4 py-1.5 text-sm font-semibold transition",
                !planCheckSettled || (!planCheckError && hasAgentCapacity && allEmails.length === 0)
                  ? "cursor-not-allowed bg-slate-700/60 text-slate-500"
                  : hasAgentCapacity
                    ? "cursor-pointer bg-orange-600 text-white hover:bg-orange-500"
                    : "cursor-pointer border border-white/15 bg-white/5 text-slate-200 hover:bg-white/10 hover:text-white",
              ].join(" ")}
            >
              <span>
                {!planCheckSettled
                  ? "Checking plan…"
                  : planCheckError
                    ? "Retry plan check"
                    : "Continue to set permissions"}
              </span>
              {planCheckSettled && !planCheckError && !hasAgentCapacity && (
                <LockOutlined className="text-xs text-slate-400" />
              )}
            </button>
          ) : (
            <button
              type="button"
              onClick={handleSendInvite}
              disabled={isSubmitting || allEmails.length === 0 || !hasAgentCapacity}
              className={[
                "rounded-lg px-4 py-1.5 text-sm font-semibold transition",
                isSubmitting || allEmails.length === 0 || !hasAgentCapacity
                  ? "cursor-not-allowed bg-slate-700/60 text-slate-500"
                  : "cursor-pointer bg-orange-600 text-white hover:bg-orange-500",
              ].join(" ")}
            >
              {isSubmitting ? "Sending…" : "Send Invite"}
            </button>
          )}
        </div>
      </div>

      {/* Main Content Area */}
      <div className="flex-1 overflow-y-auto px-8 py-8">
        {step === "INVITE" ? (
          /* STEP 1: INVITE TEAMMATES FORM */
          <div className="max-w-[560px] space-y-10">
            {planCheckSettled && planCheckError && (
              <div className="flex items-start justify-between gap-4 rounded-xl border border-amber-400/25 bg-amber-400/10 p-4">
                <div>
                  <p className="text-sm font-semibold text-amber-100">Plan limit could not be checked</p>
                  <p className="mt-1 text-xs leading-5 text-amber-200/75">{planCheckError}</p>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    if (plan.error) void plan.refresh();
                    if (agentUsageError) setAgentUsageRefreshKey((current) => current + 1);
                  }}
                  className="shrink-0 rounded-lg border border-amber-300/25 bg-amber-200/10 px-3 py-1.5 text-xs font-semibold text-amber-100 transition hover:bg-amber-200/15"
                >
                  Try again
                </button>
              </div>
            )}

            {planUsageReady && !hasAgentCapacity && (
              <div className="flex items-start justify-between gap-4 rounded-xl border border-white/10 bg-[#161822] p-4">
                <div>
                  <p className="text-sm font-semibold text-white">Teammate limit reached</p>
                  <p className="mt-1 text-xs leading-5 text-slate-400">
                    {agentLimit == null
                      ? "This plan does not currently allow another active teammate."
                      : `${activeAgentCount} of ${agentLimit} active teammate places are in use.`}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() =>
                    window.dispatchEvent(
                      new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
                        detail: { requirementKey: "MAX_AGENTS" },
                      }),
                    )
                  }
                  className="inline-flex shrink-0 items-center gap-1.5 rounded-lg border border-white/15 bg-white/5 px-3 py-1.5 text-xs font-semibold text-slate-200 transition hover:bg-white/10 hover:text-white cursor-pointer"
                >
                  <LockOutlined className="text-[11px] text-slate-400" />
                  <span>Upgrade plan</span>
                </button>
              </div>
            )}

            {formError && (
              <div className="rounded-xl border border-rose-500/25 bg-rose-500/10 px-4 py-3 text-xs leading-5 text-rose-200">
                {formError}
              </div>
            )}

            <section className="space-y-3">
              <div>
                <h2 className="text-[15px] font-bold text-white">
                  {allEmails.length > 0
                    ? `Invite ${allEmails.length} teammate${allEmails.length > 1 ? "s" : ""}`
                    : "Invite teammates"}
                </h2>
                <p className="mt-1.5 text-[13px] leading-relaxed text-slate-400">
                  You can invite multiple teammates by separating them with a comma, space or newline.
                </p>
              </div>

              {/* Intercom-style Multi-email Chip Container */}
              <div
                onClick={() => document.getElementById("invite-email-chip-input")?.focus()}
                className={`min-h-[120px] w-full cursor-text rounded-xl border bg-[#12131a] p-3 transition ${
                  emailError
                    ? "border-rose-500/60 focus-within:border-rose-500 focus-within:ring-1 focus-within:ring-rose-500/30"
                    : "border-white/10 focus-within:border-orange-500/50 focus-within:ring-1 focus-within:ring-orange-500/20"
                }`}
              >
                <div className="flex flex-wrap items-center gap-2">
                  {emailList.map((email, idx) => (
                    <span
                      key={idx}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-orange-500/30 bg-orange-500/10 px-3 py-1 text-xs font-medium text-orange-200 shadow-sm"
                    >
                      {email}
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          removeEmailChip(idx);
                        }}
                        className="cursor-pointer text-orange-300 hover:text-white transition"
                      >
                        ✕
                      </button>
                    </span>
                  ))}

                  <input
                    id="invite-email-chip-input"
                    type="text"
                    value={emailInput}
                    onChange={(e) => {
                      const val = e.target.value;
                      if (val.includes(",") || val.includes(" ") || val.includes("\n")) {
                        const remaining = addEmailsFromText(val);
                        setEmailInput(remaining);
                      } else {
                        setEmailInput(val);
                        if (emailError) setEmailError(null);
                      }
                    }}
                    onKeyDown={handleKeyDownEmail}
                    onPaste={handlePasteEmail}
                    placeholder={
                      emailList.length === 0
                        ? "e.g. alex@company.com, sarah@company.com"
                        : "Type next email and press Enter..."
                    }
                    className="min-w-[220px] flex-1 bg-transparent py-1 text-xs text-white outline-none placeholder:text-slate-500"
                  />
                </div>
              </div>

              {emailError ? (
                <p className="text-xs font-medium text-rose-400">{emailError}</p>
              ) : (
                <p className="text-xs text-slate-500">
                  Format: <span className="text-slate-400">name@company.com</span> · Press Enter, Space, or Comma to add each teammate.
                </p>
              )}

            </section>

            <section className="space-y-5">
              <div>
                <div className="flex items-center gap-2">
                  <h2 className="text-[15px] font-bold text-white">
                    Configure their Inboxes
                  </h2>
                  <span className="rounded-md bg-slate-700/50 px-2 py-0.5 text-[11px] font-semibold tracking-wide text-slate-400">
                    Optional
                  </span>
                </div>
                <p className="mt-1.5 text-[13px] leading-relaxed text-slate-400">
                  Choose which inboxes your teammates should be added to.
                </p>
              </div>

              <div className="space-y-2">
                <label className="block text-[11px] font-bold uppercase tracking-[0.14em] text-slate-500">
                  Primary Inbox
                </label>
                <InboxDropdown
                  id="primary-inbox"
                  selected={primaryInboxes}
                  onChange={setPrimaryInboxes}
                />
              </div>

              <div className="space-y-2">
                <label className="block text-[11px] font-bold uppercase tracking-[0.14em] text-slate-500">
                  Secondary Inbox
                </label>
                <InboxDropdown
                  id="secondary-inbox"
                  selected={secondaryInboxes}
                  onChange={setSecondaryInboxes}
                />
              </div>
            </section>
          </div>
        ) : (
          /* STEP 2: SET PERMISSIONS MATRIX (INTERCOM DESIGN) */
          <div className="max-w-[760px] space-y-8 pb-16">
            <div>
              <h2 className="text-[18px] font-bold text-white">Set permissions</h2>
              <p className="mt-1 text-xs text-slate-400">
                Custom permissions allow you to give teammates access to only what they need.
              </p>
            </div>

            {/* Radio Selection: Seat Type */}
            <div className="space-y-3">
              <label className="block text-[11px] font-bold uppercase tracking-[0.14em] text-slate-400">
                Seat Type
              </label>

              <div className="grid grid-cols-2 gap-4">
                {/* Full seat */}
                <div
                  onClick={() => handleSeatTypeChange("FULL_SEAT")}
                  className={`cursor-pointer rounded-xl border p-4 transition ${seatType === "FULL_SEAT"
                    ? "border-orange-500 bg-orange-500/10 ring-1 ring-orange-500/40"
                    : "border-white/10 bg-[#12131a] hover:border-white/20"
                    }`}
                >
                  <div className="flex items-center gap-3">
                    <input
                      type="radio"
                      checked={seatType === "FULL_SEAT"}
                      onChange={() => handleSeatTypeChange("FULL_SEAT")}
                      className="accent-orange-500"
                    />
                    <div>
                      <h4 className="text-sm font-semibold text-white">Full seat</h4>
                      <p className="mt-0.5 text-xs text-slate-400">
                        Full access to all assigned features, response actions, and permissions.
                      </p>
                    </div>
                  </div>
                </div>

                {/* Lite seat */}
                <div
                  onClick={() => handleSeatTypeChange("LITE_SEAT")}
                  className={`cursor-pointer rounded-xl border p-4 transition ${seatType === "LITE_SEAT"
                    ? "border-amber-500/80 bg-amber-500/10 ring-1 ring-amber-500/40"
                    : "border-white/10 bg-[#12131a] hover:border-white/20"
                    }`}
                >
                  <div className="flex items-center gap-3">
                    <input
                      type="radio"
                      checked={seatType === "LITE_SEAT"}
                      onChange={() => handleSeatTypeChange("LITE_SEAT")}
                      className="accent-amber-500"
                    />
                    <div>
                      <h4 className="text-sm font-semibold text-amber-300">Lite seat</h4>
                      <p className="mt-0.5 text-xs text-slate-400">
                        Restricted view-only / collaborator seat type (Read-only notes & reports).
                      </p>
                    </div>
                  </div>
                </div>
              </div>

              {/* Dynamic Helper Alert Banner */}
              {seatType === "LITE_SEAT" ? (
                <div className="flex items-center gap-2.5 rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-xs text-amber-200">
                  <svg className="h-4 w-4 text-amber-400 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
                  </svg>
                  <span>
                    <strong>Lite Seat active:</strong> Restricted to internal notes &amp; read-only collaboration. Action permissions and AI Copilot require a Full Seat.
                  </span>
                </div>
              ) : (
                <div className="flex items-center gap-2.5 rounded-xl border border-orange-500/20 bg-orange-500/5 p-3 text-xs text-orange-200">
                  <svg className="h-4 w-4 text-orange-400 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z" />
                  </svg>
                  <span>
                    <strong>Full Seat active:</strong> Teammates have full permissions to directly respond to customers and participate in auto-assignment.
                  </span>
                </div>
              )}
            </div>

            {/* Role & Allow All Row */}
            <div className="space-y-4 pt-2">
              <div className="flex items-center justify-between">
                <div>
                  <label className="block text-[11px] font-bold uppercase tracking-[0.14em] text-slate-400">
                    Role
                  </label>
                  <select
                    value={customRoleId || role}
                    onChange={(e) => {
                      const val = e.target.value;
                      if (val === "CUSTOM") {
                        setCustomRoleId("");
                        setRole("CUSTOM");
                        return;
                      }

                      const foundRole = customRoles.find((r) => r.id === val);
                      if (foundRole) {
                        setCustomRoleId(foundRole.id);
                        if (foundRole.name === "Owner") setRole("OWNER");
                        else if (foundRole.name === "Admin") setRole("ADMIN");
                        else if (foundRole.name === "Agent / Teammate" || foundRole.name === "Agent") setRole("AGENT");
                        else setRole("CUSTOM");

                        if (foundRole.permissions) {
                          const newPerms: Record<string, boolean> = {};
                          const newModuleValues: Record<string, string> = {};
                          schemas.forEach((mod) => {
                            const modConfig = foundRole.permissions?.[mod.key];
                            const perms = mod.permissions || [];
                            if (isStructuredModule(mod)) {
                              newModuleValues[mod.key] = modConfig?.access || getDefaultModuleValue(mod);
                              return;
                            }

                            if (modConfig?.access === "ALL") {
                              perms.forEach((p) => (newPerms[p.key] = true));
                            } else if (modConfig?.access === "SOME" && Array.isArray(modConfig.granted)) {
                              perms.forEach((p) => {
                                newPerms[p.key] = modConfig.granted.includes(p.key);
                              });
                            } else {
                              perms.forEach((p) => (newPerms[p.key] = false));
                            }
                          });
                          setSelectedPermissions(newPerms);
                          setSelectedModuleValues((prev) => ({
                            ...prev,
                            ...newModuleValues,
                          }));
                        }
                      } else {
                        setCustomRoleId("");
        handleRoleChange(val as "OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM");
                      }
                    }}
                    disabled={seatType === "LITE_SEAT"}
                    className={`mt-2 rounded-lg border border-white/10 bg-[#12131a] px-3.5 py-2 text-xs font-semibold text-white outline-none focus:border-orange-500/50 ${
                      seatType === "LITE_SEAT" ? "opacity-60 cursor-not-allowed" : ""
                    }`}
                  >
                    <option value="CUSTOM">Custom Permissions</option>
                    {seatType !== "LITE_SEAT" && (
                      <>
                        {customRoles.filter((r) => r.isSystem).length > 0 && (
                          <optgroup label="System Roles">
                            {customRoles
                              .filter((r) => r.isSystem)
                              .filter((r) => r.name !== "Owner")
                              .map((sRole) => (
                                <option key={sRole.id} value={sRole.id}>
                                  {sRole.name}
                                </option>
                              ))}
                          </optgroup>
                        )}
                        {customRoles.filter((r) => !r.isSystem).length > 0 && (
                          <optgroup label="Custom Roles">
                            {customRoles
                              .filter((r) => !r.isSystem)
                              .map((cRole) => (
                                <option key={cRole.id} value={cRole.id}>
                                  {cRole.name}
                                </option>
                              ))}
                          </optgroup>
                        )}
                      </>
                    )}
                  </select>
                  {seatType === "LITE_SEAT" && (
                    <p className="mt-1 text-[11px] text-amber-400/90 font-medium">
                      * Lite Seat is locked to Custom Permissions (restricted view-only access).
                    </p>
                  )}
                </div>

                {seatType !== "LITE_SEAT" && (
                  <button
                    type="button"
                    onClick={handleAllowAll}
                    className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-xs font-semibold text-slate-300 transition hover:bg-white/10 hover:text-white"
                  >
                    Allow all
                  </button>
                )}
              </div>
            </div>

            {/* Dynamic Accordion Permissions List matching TeammateDetailDrawer */}
            <div className="space-y-3">
              {(schemas || []).map((mod) => {
                if (!mod) return null;
                const perms = Array.isArray(mod.permissions) ? mod.permissions : [];
                const structuredModule = isStructuredModule(mod);
                const status = getModuleBadgeStatus(mod);
                const isExpanded = expandedModules[mod.key];
                const allKeys = perms.map((p) => p.key);
                const selectablePerms =
                  seatType === "LITE_SEAT" ? perms.filter((p) => p.liteAllowed) : perms;
                const selectedCount = perms.filter((p) => {
                  const lockedByLite = seatType === "LITE_SEAT" && !p.liteAllowed;
                  return !lockedByLite && selectedPermissions[p.key];
                }).length;
                const isAllChecked =
                  selectablePerms.length > 0 &&
                  selectablePerms.every((p) => selectedPermissions[p.key]);
                const moduleValue =
                  seatType === "LITE_SEAT" && mod.key === "copilot"
                    ? "OFF"
                    : selectedModuleValues[mod.key] || getDefaultModuleValue(mod);

                // Group permissions by Category (e.g. Inbox categories)
                const categories: Record<string, PermissionItem[]> = {};
                perms.forEach((p) => {
                  const catName = p.category || "__DEFAULT__";
                  if (!categories[catName]) categories[catName] = [];
                  categories[catName].push(p);
                });

                return (
                  <div
                    key={mod.key}
                    className="rounded-xl border border-white/10 bg-[#12131a] overflow-hidden transition"
                  >
                    {/* Accordion Header */}
                    <div
                      onClick={() => toggleModuleExpand(mod.key)}
                      className="flex cursor-pointer items-center justify-between px-5 py-4 hover:bg-white/[0.02]"
                    >
                      <div className="flex flex-col">
                        <span className="text-sm font-semibold text-white">
                          {mod.name}
                        </span>
                        {!structuredModule && allKeys.length > 0 && (
                          <span className="mt-0.5 text-[11px] text-slate-400">
                            {selectedCount} / {allKeys.length} enabled
                          </span>
                        )}
                      </div>

                      <div className="flex items-center gap-3" onClick={(e) => e.stopPropagation()}>
                        {/* Dynamic Status Badge */}
                        <span
                          className={[
                            "rounded-full px-2.5 py-0.5 text-[11px] font-semibold transition",
                            structuredModule
                              ? moduleValue === "OFF"
                                ? "bg-slate-800 text-slate-400 border border-slate-700"
                                : "bg-orange-500/15 text-orange-300 border border-orange-500/30"
                              : status === "ALL"
                                ? "bg-orange-500/15 text-orange-300 border border-orange-500/30"
                                : status === "SOME"
                                  ? "bg-amber-500/15 text-amber-300 border border-amber-500/30"
                                  : "bg-slate-800 text-slate-400 border border-slate-700",
                          ].join(" ")}
                        >
                          {structuredModule
                            ? getModuleValueLabel(mod, moduleValue)
                            : status === "ALL"
                              ? "All permissions"
                              : status === "SOME"
                                ? "Some permissions"
                                : "No permissions"}
                        </span>

                        <svg
                          onClick={() => toggleModuleExpand(mod.key)}
                          xmlns="http://www.w3.org/2000/svg"
                          fill="none"
                          viewBox="0 0 24 24"
                          strokeWidth={2}
                          stroke="currentColor"
                          className={`h-4 w-4 cursor-pointer text-slate-400 transition-transform ${isExpanded ? "rotate-180" : ""
                            }`}
                        >
                          <path
                            strokeLinecap="round"
                            strokeLinejoin="round"
                            d="M19.5 8.25l-7.5 7.5-7.5-7.5"
                          />
                        </svg>
                      </div>
                    </div>

                    {/* Accordion Body */}
                    {isExpanded && (
                      <div className="border-t border-white/5 bg-black/20 px-5 py-4 space-y-4">
                        {structuredModule ? (
                          <div className="space-y-2">
                            {(mod.options || []).map((opt) => {
                              const isOptionSelected = moduleValue === opt.value;
                              const lockedByLite =
                                seatType === "LITE_SEAT" &&
                                mod.key === "copilot" &&
                                opt.value !== "OFF";
                              return (
                                <label
                                  key={opt.value}
                                  className={`flex items-start gap-3 rounded-lg border px-3.5 py-2.5 transition ${
                                    lockedByLite
                                      ? "cursor-not-allowed border-white/5 bg-white/[0.01] opacity-50"
                                      : isOptionSelected
                                        ? "cursor-pointer border-orange-500/50 bg-orange-500/10"
                                        : "cursor-pointer border-white/5 bg-white/[0.02] hover:border-white/15"
                                  }`}
                                >
                                  <input
                                    type="radio"
                                    name={`module-option-${mod.key}`}
                                    disabled={lockedByLite}
                                    checked={isOptionSelected}
                                    onChange={() => handleSelectModuleOption(mod.key, opt.value)}
                                    className="mt-0.5 h-3.5 w-3.5 accent-orange-500"
                                  />
                                  <div className="min-w-0 flex items-center gap-2">
                                    <span className="text-xs font-medium text-white">{opt.label}</span>
                                    {lockedByLite && (
                                      <span className="rounded bg-amber-500/15 px-1.5 py-0.5 text-[10px] font-medium text-amber-300">
                                        Full seat only
                                      </span>
                                    )}
                                  </div>
                                </label>
                              );
                            })}
                          </div>
                        ) : (
                          <>
                            {/* Master Select All Row */}
                            <div className="flex items-center justify-between border-b border-white/5 pb-3">
                              <label
                                className={`flex items-center gap-2.5 text-xs font-semibold ${
                                  selectablePerms.length === 0
                                    ? "cursor-not-allowed text-slate-500 opacity-50"
                                    : "cursor-pointer text-slate-300 hover:text-white"
                                }`}
                              >
                                <input
                                  type="checkbox"
                                  disabled={selectablePerms.length === 0}
                                  checked={isAllChecked}
                                  onChange={(e) => handleSelectAllModule(mod.key, e.target.checked)}
                                  className="h-4 w-4 rounded border-white/20 bg-slate-800 accent-orange-500 focus:ring-0 focus:ring-offset-0"
                                />
                                {seatType === "LITE_SEAT"
                                  ? selectablePerms.length === 0
                                    ? "No Lite Seat permissions in this module"
                                    : "Select all Lite Seat permissions"
                                  : "Select all"}
                              </label>
                            </div>

                            {/* Categorized Permissions */}
                            {Object.entries(categories).map(([catName, items]) => (
                              <div key={catName} className="space-y-3">
                                {catName !== "__DEFAULT__" && (
                                  <h5 className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                                    {catName}
                                  </h5>
                                )}

                                <div className="space-y-2.5">
                                  {items.map((item) => {
                                    const lockedByLite =
                                      seatType === "LITE_SEAT" && !item.liteAllowed;
                                    const checked =
                                      !lockedByLite && !!selectedPermissions[item.key];
                                    return (
                                      <label
                                        key={item.key}
                                        className={`flex items-center gap-2.5 text-xs transition ${item.indented ? "ml-6" : ""} ${
                                          lockedByLite
                                            ? "cursor-not-allowed text-slate-500 opacity-50"
                                            : "cursor-pointer text-slate-300 hover:text-white"
                                        }`}
                                      >
                                        {item.indented && (
                                          <span className="text-slate-600 font-mono text-[11px]">└</span>
                                        )}
                                        <input
                                          type="checkbox"
                                          disabled={lockedByLite}
                                          checked={checked}
                                          onChange={() => handleTogglePermission(item.key)}
                                          className="h-4 w-4 rounded border-white/20 bg-slate-800 accent-orange-500 focus:ring-0 focus:ring-offset-0"
                                        />
                                        <span>{item.label}</span>
                                        {lockedByLite && (
                                          <span className="rounded bg-amber-500/15 px-1.5 py-0.5 text-[10px] font-medium text-amber-300">
                                            Full seat only
                                          </span>
                                        )}
                                      </label>
                                    );
                                  })}
                                </div>
                              </div>
                            ))}
                          </>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
