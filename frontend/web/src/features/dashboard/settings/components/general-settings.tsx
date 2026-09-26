"use client";

import React, { useState, useEffect } from "react";
import { useToast } from "./status-toast";
import { workspaceService, WorkspaceSettings } from "@/services/workspace.service";
import { ApiError } from "@/services/api";

export function GeneralSettings() {
  const { showToast, ToastComponent } = useToast();

  const [activeTenantId, setActiveTenantId] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const [isSaving, setIsSaving] = useState(false);
  const [isCopied, setIsCopied] = useState(false);

  // Form states
  const [settings, setSettings] = useState<WorkspaceSettings>({
    id: "",
    name: "NexusHub Workspace",
    customerFacingName: "",
    appId: "dwjh59ys",
    timezone: "Asia/Ho_Chi_Minh",
    enableCompanies: true,
    preventCompanyUpdates: false,
    enableTestWorkspace: false,
    showAttribution: true,
    disableTeamMentions: false,
    hideCsatScores: false,
  });

  const [deleteConfirmName, setDeleteConfirmName] = useState("");
  const [isDeleting, setIsDeleting] = useState(false);
  const [deletionScheduled, setDeletionScheduled] = useState(false);

  // null = tải được bình thường (form dưới hiển thị dữ liệu thật). Khác null = KHÔNG render
  // form với dữ liệu mặc định giả — trước đây lỗi tải chỉ console.error rồi vẫn hiện form với
  // `settings` khởi tạo (tên giả "NexusHub Workspace"...), khiến owner tưởng sửa được trong khi
  // mọi request đều sẽ thất bại. Vô hại trước P2 vì khoá tenant chưa có tác dụng thật; giờ
  // gateway chặn thật (403 TENANT_LOCKED) nên phải phân biệt rõ.
  const [loadError, setLoadError] = useState<{ locked: boolean; message: string } | null>(null);

  useEffect(() => {
    const storedActiveId = localStorage.getItem("activeWorkspaceId");
    if (storedActiveId) {
      setActiveTenantId(storedActiveId);
      loadSettings(storedActiveId);
    } else {
      setLoading(false);
    }
  }, []);

  const loadSettings = async (tenantId: string) => {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await workspaceService.getSettings(tenantId);
      setSettings(data);
    } catch (err) {
      console.error("Failed to load settings:", err);
      const locked =
        err instanceof ApiError &&
        !!err.data &&
        typeof err.data === "object" &&
        (err.data as { error?: unknown }).error === "TENANT_LOCKED";
      setLoadError({
        locked,
        message: err instanceof ApiError ? err.message : "Failed to load workspace settings",
      });
    } finally {
      setLoading(false);
    }
  };

  const handleCopyAppId = async () => {
    try {
      await navigator.clipboard.writeText(settings.appId);
      setIsCopied(true);
      showToast("App ID copied to clipboard!", "success");
      setTimeout(() => setIsCopied(false), 2000);
    } catch (err) {
      showToast("Failed to copy App ID", "error");
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeTenantId) return;

    setIsSaving(true);
    try {
      const updated = await workspaceService.updateSettings(activeTenantId, settings);
      setSettings(updated);
      showToast("Workspace settings saved successfully!", "success");
    } catch (err) {
      console.error("Failed to save settings:", err);
      showToast("Failed to save workspace settings", "error");
    } finally {
      setIsSaving(false);
    }
  };

  const handleDeleteWorkspace = async () => {
    if (!activeTenantId || deleteConfirmName !== settings.name) return;
    setIsDeleting(true);
    try {
      await workspaceService.deleteWorkspace(activeTenantId, deleteConfirmName);
      showToast("Workspace scheduled for deletion in 14 days", "info");
      // Từ đây mọi request tới workspace này (kể cả tải lại settings) sẽ ăn 403 TENANT_LOCKED —
      // không gọi lại loadSettings, chuyển thẳng sang panel xác nhận riêng.
      setDeletionScheduled(true);
    } catch (err) {
      showToast("Failed to delete workspace. Check your name confirmation.", "error");
    } finally {
      setIsDeleting(false);
    }
  };

  if (loading) {
    return (
      <div className="flex h-full items-center justify-center bg-[#090a0d] text-slate-400">
        <div className="flex items-center gap-2 text-xs">
          <div className="h-4 w-4 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
          <span>Loading workspace settings...</span>
        </div>
      </div>
    );
  }

  if (deletionScheduled) {
    return (
      <div className="flex h-full items-center justify-center bg-[#090a0d] px-8 text-center">
        <div className="max-w-md space-y-2">
          <h2 className="text-lg font-bold text-white">Workspace scheduled for deletion</h2>
          <p className="text-sm text-slate-400">
            This workspace will be permanently deleted after the retention window ends. Contact an
            administrator before then if you want to restore it.
          </p>
        </div>
      </div>
    );
  }

  if (loadError) {
    return (
      <div className="flex h-full items-center justify-center bg-[#090a0d] px-8 text-center">
        <div className="max-w-md space-y-3">
          <h2 className="text-lg font-bold text-white">
            {loadError.locked ? "This workspace is locked" : "Couldn't load workspace settings"}
          </h2>
          <p className="text-sm text-slate-400">
            {loadError.locked
              ? "An administrator has locked this workspace. Settings are unavailable until it's restored."
              : loadError.message}
          </p>
          {!loadError.locked && (
            <button
              type="button"
              onClick={() => loadSettings(activeTenantId)}
              className="rounded-xl border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-white hover:bg-white/10"
            >
              Retry
            </button>
          )}
        </div>
      </div>
    );
  }

  return (
    <form onSubmit={handleSave} className="flex h-full flex-col overflow-hidden relative bg-[#090a0d]">
      {/* Header bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-500/10 text-indigo-400">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true" className="h-4.5 w-4.5">
              <rect x="2" y="3" width="20" height="14" rx="2" ry="2" />
              <line x1="8" y1="21" x2="16" y2="21" />
              <line x1="12" y1="17" x2="12" y2="21" />
            </svg>
          </span>
          <h1 className="text-lg font-bold text-white tracking-tight">General</h1>
        </div>

        <button
          type="submit"
          disabled={isSaving}
          className={[
            "rounded-xl px-5 py-2 text-sm font-semibold transition duration-150 shadow-md focus-visible:ring-2 focus-visible:ring-indigo-500/50",
            isSaving
              ? "bg-slate-800 text-slate-500 cursor-not-allowed"
              : "bg-white text-black hover:bg-slate-200 active:scale-95",
          ].join(" ")}
        >
          {isSaving ? "Saving..." : "Save"}
        </button>
      </div>

      {/* Main Content (Scrollable) */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6">

        {/* Card 1: Workspace name & time zone */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-white tracking-tight">
              Workspace name & time zone
            </h3>
            <p className="text-xs text-slate-400 leading-relaxed pr-4">
              The workspace time zone will affect time-dependent features across NexusHub.
            </p>
          </div>

          <div className="lg:col-span-8 space-y-5">
            {/* Name */}
            <div className="space-y-1.5">
              <label htmlFor="workspace-name" className="block text-xs font-semibold text-slate-400">Name</label>
              <input
                id="workspace-name"
                type="text"
                value={settings.name}
                onChange={(e) => setSettings({ ...settings, name: e.target.value })}
                className="w-full rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-2.5 text-[14px] text-white outline-none focus:border-indigo-500/50 focus-visible:ring-2 focus-visible:ring-indigo-500/30"
              />
            </div>

            {/* Customer-facing name */}
            <div className="space-y-1.5">
              <label htmlFor="customer-facing-name" className="block text-xs font-semibold text-slate-400">Customer-facing name</label>
              <input
                id="customer-facing-name"
                type="text"
                value={settings.customerFacingName || ""}
                onChange={(e) => setSettings({ ...settings, customerFacingName: e.target.value })}
                placeholder="Same as workspace name"
                className="w-full rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-2.5 text-[14px] text-white outline-none focus:border-indigo-500/50 focus-visible:ring-2 focus-visible:ring-indigo-500/30"
              />
              <span className="block text-[11px] text-slate-500">
                Shown to your customers in Messenger, emails, and SMS. Defaults to workspace name if blank.
              </span>
            </div>

            {/* App ID */}
            <div className="space-y-1.5">
              <label htmlFor="app-id" className="block text-xs font-semibold text-slate-400">App ID</label>
              <div className="relative flex items-center">
                <input
                  id="app-id"
                  type="text"
                  value={settings.appId || ""}
                  readOnly
                  className="w-full rounded-xl border border-white/5 bg-[#0d0e12]/60 px-4 py-2.5 pr-24 text-[14px] text-slate-400 outline-none"
                />
                <button
                  type="button"
                  onClick={handleCopyAppId}
                  aria-label="Copy App ID to clipboard"
                  className="absolute right-2 px-3.5 py-2 min-h-[36px] rounded-lg border border-white/8 bg-[#1a1b24] text-xs font-semibold text-slate-300 hover:bg-white/5 active:scale-95 transition focus-visible:ring-2 focus-visible:ring-indigo-500/50"
                >
                  {isCopied ? "Copied" : "Copy"}
                </button>
              </div>
            </div>

            {/* Time zone */}
            <div className="space-y-1.5">
              <label htmlFor="time-zone" className="block text-xs font-semibold text-slate-400">Time zone</label>
              <select
                id="time-zone"
                value={settings.timezone}
                onChange={(e) => setSettings({ ...settings, timezone: e.target.value })}
                className="w-full rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-2.5 text-[14px] text-white outline-none focus:border-indigo-500/50 focus-visible:ring-2 focus-visible:ring-indigo-500/30"
              >
                <option value="America/Los_Angeles">America/Los_Angeles</option>
                <option value="Asia/Ho_Chi_Minh">Asia/Ho_Chi_Minh</option>
                <option value="Europe/London">Europe/London</option>
                <option value="Asia/Tokyo">Asia/Tokyo</option>
              </select>
            </div>
          </div>
        </div>

        {/* Card 2: Companies */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-white tracking-tight">Companies</h3>
            <p className="text-xs text-slate-400 leading-relaxed">
              Groups all the users from the same company together.
            </p>
          </div>

          <div className="lg:col-span-8 space-y-4">
            <div className="flex items-center justify-between">
              <label htmlFor="enable-companies" className="cursor-pointer text-xs font-semibold text-slate-200">
                Enable company related features
              </label>
              <input
                id="enable-companies"
                type="checkbox"
                checked={settings.enableCompanies}
                onChange={(e) => setSettings({ ...settings, enableCompanies: e.target.checked })}
                className="h-4 w-4 accent-indigo-500 cursor-pointer focus-visible:ring-2 focus-visible:ring-indigo-500/50"
              />
            </div>
            <div className="flex items-center justify-between">
              <label htmlFor="prevent-company-updates" className="cursor-pointer text-xs font-semibold text-slate-200">
                Prevent company attribute updates on Messenger
              </label>
              <input
                id="prevent-company-updates"
                type="checkbox"
                checked={settings.preventCompanyUpdates}
                onChange={(e) => setSettings({ ...settings, preventCompanyUpdates: e.target.checked })}
                className="h-4 w-4 accent-indigo-500 cursor-pointer focus-visible:ring-2 focus-visible:ring-indigo-500/50"
              />
            </div>
          </div>
        </div>

        {/* Card 3: Test workspace */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-white tracking-tight">Test workspace</h3>
            <p className="text-xs text-slate-400 leading-relaxed">
              Experiment with features and integrations in a risk-free environment.
            </p>
          </div>
          <div className="lg:col-span-8 flex items-center justify-between">
            <label htmlFor="enable-test-workspace" className="cursor-pointer text-xs font-semibold text-slate-200">
              Enable test workspace
            </label>
            <input
              id="enable-test-workspace"
              type="checkbox"
              checked={settings.enableTestWorkspace}
              onChange={(e) => setSettings({ ...settings, enableTestWorkspace: e.target.checked })}
              className="h-4 w-4 accent-indigo-500 cursor-pointer focus-visible:ring-2 focus-visible:ring-indigo-500/50"
            />
          </div>
        </div>

        {/* Card 4: Delete workspace (Danger Zone) */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-red-500/20 bg-[#12131a] p-6 lg:grid-cols-12">
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-red-400 tracking-tight">Delete workspace</h3>
            <p className="text-xs text-slate-400 leading-relaxed">
              You can delete this workspace by entering your workspace name and confirming. Scheduled within 14 days.
            </p>
          </div>
          <div className="lg:col-span-8 space-y-3">
            <label htmlFor="delete-confirm-name" className="block text-xs font-semibold text-slate-400">
              Enter full workspace name to confirm
            </label>
            <div className="flex gap-3">
              <input
                id="delete-confirm-name"
                type="text"
                value={deleteConfirmName}
                onChange={(e) => setDeleteConfirmName(e.target.value)}
                placeholder={settings.name}
                className="flex-1 rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-2 text-xs text-white outline-none focus:border-red-500/50 focus-visible:ring-2 focus-visible:ring-red-500/30"
              />
              <button
                type="button"
                disabled={deleteConfirmName !== settings.name || isDeleting}
                onClick={handleDeleteWorkspace}
                className={[
                  "rounded-xl px-4 py-2 text-xs font-bold transition focus-visible:ring-2 focus-visible:ring-red-500/50",
                  deleteConfirmName === settings.name
                    ? "bg-red-600 text-white hover:bg-red-500"
                    : "bg-red-950/40 text-red-700 cursor-not-allowed",
                ].join(" ")}
              >
                {isDeleting ? "Deleting..." : "Confirm delete"}
              </button>
            </div>
          </div>
        </div>

        {/* Card 5: Attribution Message */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-white tracking-tight">NexusHub Attribution Message</h3>
            <p className="text-xs text-slate-400 leading-relaxed">
              Adds a subtle attribution message at the bottom of Messenger and emails.
            </p>
          </div>
          <div className="lg:col-span-8 flex items-center justify-between">
            <label htmlFor="show-attribution" className="cursor-pointer text-xs font-semibold text-slate-200">
              Show NexusHub attribution message
            </label>
            <input
              id="show-attribution"
              type="checkbox"
              checked={settings.showAttribution}
              onChange={(e) => setSettings({ ...settings, showAttribution: e.target.checked })}
              className="h-4 w-4 accent-indigo-500 cursor-pointer focus-visible:ring-2 focus-visible:ring-indigo-500/50"
            />
          </div>
        </div>

        {/* Card 6: Team mentions */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-white tracking-tight">Team mentions</h3>
            <p className="text-xs text-slate-400 leading-relaxed">
              Control whether teammates can @mention teams in notes.
            </p>
          </div>
          <div className="lg:col-span-8 flex items-center justify-between">
            <label htmlFor="disable-team-mentions" className="cursor-pointer text-xs font-semibold text-slate-200">
              Disable team mentions in notes
            </label>
            <input
              id="disable-team-mentions"
              type="checkbox"
              checked={settings.disableTeamMentions}
              onChange={(e) => setSettings({ ...settings, disableTeamMentions: e.target.checked })}
              className="h-4 w-4 accent-indigo-500 cursor-pointer focus-visible:ring-2 focus-visible:ring-indigo-500/50"
            />
          </div>
        </div>

        {/* Card 7: CSAT score visibility */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-white tracking-tight">CSAT score visibility</h3>
            <p className="text-xs text-slate-400 leading-relaxed">
              Control whether agents can see CSAT scores in the conversation inbox.
            </p>
          </div>
          <div className="lg:col-span-8 flex items-center justify-between">
            <label htmlFor="hide-csat-scores" className="cursor-pointer text-xs font-semibold text-slate-200">
              Hide CSAT scores from agents
            </label>
            <input
              id="hide-csat-scores"
              type="checkbox"
              checked={settings.hideCsatScores}
              onChange={(e) => setSettings({ ...settings, hideCsatScores: e.target.checked })}
              className="h-4 w-4 accent-indigo-500 cursor-pointer focus-visible:ring-2 focus-visible:ring-indigo-500/50"
            />
          </div>
        </div>

      </div>

      <ToastComponent />
    </form>
  );
}
