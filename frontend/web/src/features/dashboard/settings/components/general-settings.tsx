"use client";

import React, { useState, useEffect } from "react";
import { useToast } from "./status-toast";

export function GeneralSettings() {
  const { showToast, ToastComponent } = useToast();

  const [activeWorkspaceId, setActiveWorkspaceId] = useState<string>("");
  const [workspaces, setWorkspaces] = useState<{ id: string; name: string }[]>([]);
  
  // Form states
  const [workspaceName, setWorkspaceName] = useState("QQK");
  const [customerName, setCustomerName] = useState("");
  const [appId] = useState("pq3yvh6sb");
  const [timezone, setTimezone] = useState("America/Los_Angeles");
  const [enableCompanies, setEnableCompanies] = useState(true);
  const [preventUpdates, setPreventUpdates] = useState(false);

  const [isCopied, setIsCopied] = useState(false);
  const [isSaving, setIsSaving] = useState(false);

  // Load workspace details from LocalStorage on mount
  useEffect(() => {
    const storedActiveId = localStorage.getItem("activeWorkspaceId");
    const storedWorkspaces = localStorage.getItem("workspaces");

    if (storedActiveId) {
      setActiveWorkspaceId(storedActiveId);
    }
    if (storedWorkspaces) {
      try {
        const parsed = JSON.parse(storedWorkspaces);
        setWorkspaces(parsed);
        const activeWs = parsed.find((w: { id: string }) => w.id === storedActiveId);
        if (activeWs) {
          setWorkspaceName(activeWs.name);
        }
      } catch (e) {
        console.error("Error parsing workspaces from local storage", e);
      }
    }
  }, []);

  const handleCopyAppId = async () => {
    try {
      await navigator.clipboard.writeText(appId);
      setIsCopied(true);
      showToast("App ID copied to clipboard!", "success");
      setTimeout(() => setIsCopied(false), 2000);
    } catch (err) {
      showToast("Failed to copy App ID", "error");
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsSaving(true);

    try {
      // Simulate network request
      await new Promise((resolve) => setTimeout(resolve, 800));

      // Update workspace name dynamically in LocalStorage
      if (activeWorkspaceId && workspaces.length > 0) {
        const updatedWorkspaces = workspaces.map((ws) =>
          ws.id === activeWorkspaceId ? { ...ws, name: workspaceName } : ws
        );
        localStorage.setItem("workspaces", JSON.stringify(updatedWorkspaces));
        
        // Dispatch storage change event & custom event for active window sidebar listener
        window.dispatchEvent(new Event("storage"));
        window.dispatchEvent(new Event("workspace-created"));
      }

      showToast("Settings saved successfully", "success");
    } catch (err) {
      showToast("Failed to save settings", "error");
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <form onSubmit={handleSave} className="flex h-full flex-col overflow-hidden relative">
      {/* Header bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          {/* Custom Monitor/Desktop SVG Icon */}
          <span className="flex h-8 w-8 items-center justify-center rounded-lg bg-orange-500/10 text-orange-400">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className="h-4.5 w-4.5">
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
            "rounded-xl px-5 py-2 text-sm font-semibold transition duration-150 shadow-md",
            isSaving
              ? "bg-slate-800 text-slate-500 cursor-not-allowed"
              : "bg-white text-black hover:bg-slate-200 active:scale-95",
          ].join(" ")}
        >
          {isSaving ? "Saving..." : "Save"}
        </button>
      </div>

      {/* Main Form Content (Scrollable) */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6 bg-[#090a0d]">
        
        {/* Card 1: Workspace name & time zone */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          {/* Card Left descriptions */}
          <div className="lg:col-span-4 space-y-2">
            <h3 className="text-[15px] font-bold text-white tracking-tight">
              Workspace name & time zone
            </h3>
            <p className="text-xs text-slate-400 leading-relaxed pr-4">
              The workspace time zone will affect time-dependent features across Intercom.
            </p>
          </div>

          {/* Card Right fields */}
          <div className="lg:col-span-8 space-y-5">
            {/* Name Input */}
            <div className="space-y-1.5">
              <label htmlFor="workspace-name" className="block text-xs font-semibold text-slate-400">
                Name
              </label>
              <input
                id="workspace-name"
                type="text"
                value={workspaceName}
                onChange={(e) => setWorkspaceName(e.target.value)}
                className="w-full rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-2.5 text-[14px] text-white outline-none transition focus:border-orange-500/50 focus:ring-1 focus:ring-orange-500/20"
                placeholder="Workspace name"
              />
            </div>

            {/* Customer-facing name Input */}
            <div className="space-y-1.5">
              <label htmlFor="customer-name" className="block text-xs font-semibold text-slate-400">
                Customer-facing name
              </label>
              <input
                id="customer-name"
                type="text"
                value={customerName}
                onChange={(e) => setCustomerName(e.target.value)}
                className="w-full rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-2.5 text-[14px] text-white outline-none transition focus:border-orange-500/50 focus:ring-1 focus:ring-orange-500/20"
                placeholder="Same as workspace name"
              />
              <span className="block text-[11px] text-slate-500 leading-relaxed">
                Shown to your customers in Messenger, emails, and SMS. Defaults to your workspace name if blank.
              </span>
            </div>

            {/* App ID Input */}
            <div className="space-y-1.5">
              <label htmlFor="app-id" className="block text-xs font-semibold text-slate-400">
                App ID
              </label>
              <div className="relative flex items-center">
                <input
                  id="app-id"
                  type="text"
                  value={appId}
                  readOnly
                  className="w-full rounded-xl border border-white/5 bg-[#0d0e12]/60 px-4 py-2.5 pr-20 text-[14px] text-slate-400 outline-none select-all"
                />
                <button
                  type="button"
                  onClick={handleCopyAppId}
                  className="absolute right-2 px-3 py-1.5 rounded-lg border border-white/8 bg-[#1a1b24] text-xs font-semibold text-slate-300 transition hover:bg-white/5 hover:text-white"
                >
                  {isCopied ? "Copied" : "Copy"}
                </button>
              </div>
            </div>

            {/* Time Zone Select */}
            <div className="space-y-1.5">
              <label htmlFor="timezone-select" className="block text-xs font-semibold text-slate-400">
                Time zone
              </label>
              <div className="relative">
                <select
                  id="timezone-select"
                  value={timezone}
                  onChange={(e) => setTimezone(e.target.value)}
                  className="w-full appearance-none rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-2.5 text-[14px] text-white outline-none transition focus:border-orange-500/50 focus:ring-1 focus:ring-orange-500/20"
                >
                  <option value="America/Los_Angeles">America/Los_Angeles</option>
                  <option value="Asia/Ho_Chi_Minh">Asia/Ho_Chi_Minh</option>
                  <option value="Europe/London">Europe/London</option>
                  <option value="Asia/Tokyo">Asia/Tokyo</option>
                </select>
                <span className="pointer-events-none absolute right-4 top-1/2 -translate-y-1/2 text-slate-500">
                  <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
                  </svg>
                </span>
              </div>
            </div>
          </div>
        </div>

        {/* Card 2: Companies */}
        <div className="grid grid-cols-1 gap-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 lg:grid-cols-12">
          {/* Card Left descriptions */}
          <div className="lg:col-span-4 space-y-2.5">
            <h3 className="text-[15px] font-bold text-white tracking-tight">
              Companies
            </h3>
            <p className="text-xs text-slate-400 leading-relaxed pr-4">
              Intercom treats all users as individuals, but this feature groups all the users from the same company together.
            </p>
            <a
              href="#"
              onClick={(e) => {
                e.preventDefault();
                showToast("Opening Companies help article...", "info");
              }}
              className="inline-flex items-center gap-1.5 text-xs text-sky-400 hover:text-sky-300 font-medium transition"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="h-3.5 w-3.5">
                <path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z" />
                <path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z" />
              </svg>
              How does the companies feature work
            </a>
          </div>

          {/* Card Right fields */}
          <div className="lg:col-span-8 space-y-5">
            {/* Toggle 1: Enable company features */}
            <div className="flex items-start justify-between gap-4 py-1">
              <span className="block text-xs font-semibold text-slate-200">
                Enable company related features
              </span>
              <button
                type="button"
                onClick={() => setEnableCompanies(!enableCompanies)}
                className={[
                  "relative inline-flex h-5 w-9 shrink-0 items-center rounded-full transition-colors duration-200 focus:outline-none",
                  enableCompanies ? "bg-orange-500" : "bg-slate-700",
                ].join(" ")}
                role="switch"
                aria-checked={enableCompanies}
              >
                <span
                  className={[
                    "inline-block h-3.5 w-3.5 transform rounded-full bg-white shadow transition-transform duration-200",
                    enableCompanies ? "translate-x-4.5" : "translate-x-1",
                  ].join(" ")}
                />
              </button>
            </div>

            {/* Toggle 2: Prevent attribute updates */}
            <div className="flex items-start justify-between gap-4 py-1">
              <span className="block text-xs font-semibold text-slate-200">
                Prevent company attribute updates on Messenger
              </span>
              <button
                type="button"
                onClick={() => setPreventUpdates(!preventUpdates)}
                className={[
                  "relative inline-flex h-5 w-9 shrink-0 items-center rounded-full transition-colors duration-200 focus:outline-none",
                  preventUpdates ? "bg-orange-500" : "bg-slate-700",
                ].join(" ")}
                role="switch"
                aria-checked={preventUpdates}
              >
                <span
                  className={[
                    "inline-block h-3.5 w-3.5 transform rounded-full bg-white shadow transition-transform duration-200",
                    preventUpdates ? "translate-x-4.5" : "translate-x-1",
                  ].join(" ")}
                />
              </button>
            </div>

            <span className="block text-[11px] text-slate-500 leading-relaxed">
              Enabling this will prevent tampering with the data. Workflows can still be used to collect attribute data from customers.
            </span>
          </div>
        </div>

        {/* Section 3: Test Workspace (teaser) */}
        <div className="h-px bg-white/5 my-4" />
        <div>
          <h3 className="text-[15px] font-bold text-white tracking-tight px-1 py-2">
            Test workspace
          </h3>
          <p className="text-xs text-slate-550 leading-relaxed px-1">
            Configure sandboxes and staging settings for testing your workflows. Under development.
          </p>
        </div>
      </div>

      {/* Render Toast utility in the page view */}
      <ToastComponent />
    </form>
  );
}
