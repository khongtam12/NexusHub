"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { GlobalOutlined, UsergroupDeleteOutlined, DesktopOutlined, ArrowRightOutlined } from "@ant-design/icons";
import { SettingsIcon } from "../ui/settings-icon";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { authService } from "@/services/auth.service";
import { channelService, type ChannelConfig, type ChannelResponse } from "@/services/channel.service";

function WidgetDomainRow({ channel, canManage }: { channel: ChannelResponse; canManage: boolean }) {
  const config = channel.config as ChannelConfig;
  const hasDomains = Boolean(config.domain?.trim());
  const [enforced, setEnforced] = useState(Boolean(config.enforceDomain));
  const [isSaving, setIsSaving] = useState(false);

  const handleToggle = async () => {
    const next = !enforced;
    try {
      setIsSaving(true);
      await channelService.updateChannel(channel.id, { config: { enforceDomain: next } });
      setEnforced(next);
      toast.success(next ? "Domain restriction enabled" : "Domain restriction disabled");
    } catch (err) {
      console.error("Failed to update widget domain restriction", err);
      toast.error("Failed to update domain restriction");
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="flex items-center justify-between gap-4 rounded-xl border border-white/5 bg-[#0d0e12] px-4 py-3.5 transition hover:border-white/10">
      <div className="min-w-0 space-y-1">
        <p className="truncate text-xs md:text-sm font-semibold text-white">{channel.displayName}</p>
        <div>
          {hasDomains ? (
            <code className="inline-block text-[11px] font-mono text-indigo-300 bg-indigo-500/10 border border-indigo-500/20 px-2 py-0.5 rounded">
              {config.domain}
            </code>
          ) : (
            <span className="text-xs text-slate-500 italic">No domain whitelist configured</span>
          )}
        </div>
      </div>

      <button
        type="button"
        role="switch"
        aria-checked={enforced}
        aria-label={`Restrict ${channel.displayName} to its domains`}
        title={hasDomains ? undefined : "Add a domain in Web Widget settings first"}
        disabled={!canManage || isSaving || (!hasDomains && !enforced)}
        onClick={handleToggle}
        className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 focus:outline-none disabled:cursor-not-allowed disabled:opacity-40 ${
          enforced ? "bg-indigo-600 shadow-sm shadow-indigo-600/30" : "bg-slate-700/60"
        }`}
      >
        <span
          className={`inline-block h-4 w-4 rounded-full bg-white shadow transition duration-200 ${
            enforced ? "translate-x-4" : "translate-x-0"
          }`}
        />
      </button>
    </div>
  );
}

function WidgetDomainsSection({ canManage }: { canManage: boolean }) {
  const tenantId = useActiveWorkspace();
  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [hasError, setHasError] = useState(false);

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    channelService
      .getWebWidgetChannelsByTenant(tenantId)
      .then((loaded) => {
        if (!cancelled) setChannels(loaded);
      })
      .catch((err) => {
        console.error("Failed to load web widgets", err);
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
    <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
      <div className="flex items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <GlobalOutlined className="text-indigo-400 text-xs" />
            <h2 className="text-sm font-bold text-white tracking-tight">Widget domain restrictions</h2>
          </div>
          <p className="text-xs leading-relaxed text-slate-400 mt-0.5">
            Only allow web chat widgets to run on the explicit domains you list. This prevents unauthorized third-party sites from embedding your chat widget.
          </p>
        </div>
        <Link
          href="/dashboard/settings?tab=web-widget"
          className="shrink-0 text-xs font-semibold text-indigo-400 hover:text-indigo-300 transition"
        >
          Configure widgets &rarr;
        </Link>
      </div>

      {isLoading ? (
        <div className="py-8 text-center text-xs text-slate-500">
          <div className="h-5 w-5 mx-auto mb-2 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
          Loading web widgets...
        </div>
      ) : hasError ? (
        <p className="py-4 text-center text-xs text-rose-400">Failed to load web widgets</p>
      ) : channels.length === 0 ? (
        <div className="py-6 text-center text-xs text-slate-500 italic bg-white/2 rounded-xl border border-dashed border-white/5">
          No web widgets found.{" "}
          <Link href="/dashboard/settings?tab=web-widget" className="text-indigo-400 hover:underline">
            Create a web widget
          </Link>
        </div>
      ) : (
        <div className="space-y-2.5">
          {channels.map((channel) => (
            <WidgetDomainRow key={channel.id} channel={channel} canManage={canManage} />
          ))}
        </div>
      )}
    </section>
  );
}

function SignOutTeammatesSection({ isOwner }: { isOwner: boolean }) {
  const [isConfirmOpen, setIsConfirmOpen] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleConfirm = async () => {
    try {
      setIsSubmitting(true);
      const signedOut = await authService.signOutWorkspaceTeammates();
      toast.success(`Signed out ${signedOut} teammate${signedOut === 1 ? "" : "s"}`);
      setIsConfirmOpen(false);
    } catch (err) {
      console.error("Failed to sign out teammates", err);
      toast.error("Failed to sign out teammates");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <section className="rounded-2xl border border-rose-500/20 bg-rose-500/5 p-6 space-y-4">
      <div className="flex items-start justify-between gap-4">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <UsergroupDeleteOutlined className="text-rose-400 text-sm" />
            <h2 className="text-sm font-bold text-rose-200 tracking-tight">Sign out all teammates</h2>
          </div>
          <p className="text-xs leading-relaxed text-slate-400 max-w-xl">
            Immediately invalidate all active sessions for every user in this workspace. Use this emergency control if you suspect account credential leakage or a security compromise.
          </p>
        </div>

        <button
          type="button"
          onClick={() => setIsConfirmOpen(true)}
          className="shrink-0 rounded-xl bg-rose-600/15 border border-rose-500/30 px-4 py-2 text-xs font-semibold text-rose-300 hover:bg-rose-500/25 transition shadow-sm"
        >
          Sign out all
        </button>
      </div>

      <ConfirmModal
        isOpen={isConfirmOpen}
        title="Sign out all teammates?"
        description="Everyone in this workspace will be immediately logged out across all devices and required to re-authenticate."
        confirmText="Sign out all"
        variant="danger"
        isLoading={isSubmitting}
        onConfirm={handleConfirm}
        onClose={() => setIsConfirmOpen(false)}
      />
    </section>
  );
}

export function SecuritySettings() {
  const { hasPermission, isSuperAdmin, userRole } = usePermissions();
  const canManage = isSuperAdmin || userRole === "ADMIN" || hasPermission("settings:general");

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* Top Header Bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon name="security" className="h-4.5 w-4.5 text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold text-white tracking-tight">Security</h1>
            <p className="text-xs text-slate-400 hidden sm:block">
              Control where web widgets run, manage active authentication sessions, and enforce access controls.
            </p>
          </div>
        </div>
      </div>

      {/* Main Content Area */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6">
        <WidgetDomainsSection canManage={canManage} />

        {canManage && <SignOutTeammatesSection isOwner={userRole === "OWNER"} />}

        {/* Your Sessions Section */}
        <section className="flex items-center justify-between gap-4 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 shadow-sm">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <DesktopOutlined className="text-indigo-400 text-xs" />
              <h2 className="text-sm font-bold text-white tracking-tight">Your personal active sessions</h2>
            </div>
            <p className="text-xs text-slate-400">
              Review all devices currently authenticated with your personal credentials and revoke inactive sessions.
            </p>
          </div>

          <Link
            href="/dashboard/profile"
            className="flex items-center gap-1.5 shrink-0 rounded-xl border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-slate-200 hover:bg-white/10 hover:text-white transition"
          >
            Manage profile
            <ArrowRightOutlined className="text-[10px]" />
          </Link>
        </section>
      </div>
    </div>
  );
}
