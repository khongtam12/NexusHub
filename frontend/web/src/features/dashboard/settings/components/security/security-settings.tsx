"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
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
    <div className="flex items-center justify-between gap-4 rounded-xl border border-white/10 bg-[#161820] px-4 py-3">
      <div className="min-w-0">
        <p className="truncate text-sm font-semibold text-white">{channel.displayName}</p>
        <p className="truncate text-xs text-slate-400">{hasDomains ? config.domain : "No domains added yet"}</p>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={enforced}
        aria-label={`Restrict ${channel.displayName} to its domains`}
        title={hasDomains ? undefined : "Add a domain in Web Widget settings first"}
        disabled={!canManage || isSaving || (!hasDomains && !enforced)}
        onClick={handleToggle}
        className={`relative inline-flex h-5 w-9 shrink-0 rounded-full border-2 border-transparent transition-colors disabled:cursor-not-allowed disabled:opacity-40 ${
          enforced ? "bg-orange-500" : "bg-slate-700"
        }`}
      >
        <span
          className={`inline-block h-4 w-4 rounded-full bg-white shadow transition ${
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
    <section className="space-y-3 rounded-xl border border-white/10 bg-[#1c1e28] p-5">
      <div>
        <h3 className="text-sm font-bold text-white">Widget domains</h3>
        <p className="mt-1 text-xs leading-relaxed text-slate-400">
          Only let a web widget run on the domains you listed for it. This stops other websites from embedding your
          widget in a browser. Requests sent outside a browser are not blocked.
        </p>
      </div>

      {isLoading ? (
        <p className="py-4 text-center text-sm text-slate-500">Loading...</p>
      ) : hasError ? (
        <p className="py-4 text-center text-sm text-slate-500">Failed to load web widgets</p>
      ) : channels.length === 0 ? (
        <p className="py-4 text-center text-sm text-slate-500">
          No web widgets yet.{" "}
          <Link href="/dashboard/settings?tab=web-widget" className="text-orange-400 hover:underline">
            Create one
          </Link>
        </p>
      ) : (
        <div className="space-y-2">
          {channels.map((channel) => (
            <WidgetDomainRow key={channel.id} channel={channel} canManage={canManage} />
          ))}
        </div>
      )}

      <Link href="/dashboard/settings?tab=web-widget" className="inline-block text-xs text-orange-400 hover:underline">
        Manage widget domains
      </Link>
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
    <section className="space-y-3 rounded-xl border border-white/10 bg-[#1c1e28] p-5">
      <div>
        <h3 className="text-sm font-bold text-white">Sign out all teammates</h3>
        <p className="mt-1 text-xs leading-relaxed text-slate-400">
          Use this if you suspect an account was compromised. Everyone in this workspace is signed out on all their
          devices, except you{isOwner ? "" : " and the workspace owners"}. Teammates who belong to other workspaces are
          signed out of those too.
        </p>
      </div>
      <button
        type="button"
        onClick={() => setIsConfirmOpen(true)}
        className="rounded-lg border border-red-500/40 px-4 py-1.5 text-xs font-bold text-red-400 transition hover:bg-red-500/10"
      >
        Sign out all teammates
      </button>

      <ConfirmModal
        isOpen={isConfirmOpen}
        title="Sign out all teammates?"
        description="They will need to log in again. Any work that is not saved may be lost."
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
    <div className="mx-auto w-full max-w-3xl flex-1 space-y-5 overflow-y-auto bg-[#161820] p-6 text-slate-100 md:p-8">
      <div>
        <h2 className="text-lg font-bold text-white">Security</h2>
        <p className="mt-1 text-sm text-slate-400">Control where your widgets run and who stays signed in.</p>
      </div>

      <WidgetDomainsSection canManage={canManage} />

      {canManage && <SignOutTeammatesSection isOwner={userRole === "OWNER"} />}

      <section className="flex items-center justify-between gap-4 rounded-xl border border-white/10 bg-[#1c1e28] p-5">
        <div>
          <h3 className="text-sm font-bold text-white">Your sessions</h3>
          <p className="mt-1 text-xs text-slate-400">See the devices you are signed in on and sign out of them.</p>
        </div>
        <Link href="/dashboard/profile" className="shrink-0 text-xs font-semibold text-orange-400 hover:underline">
          Open profile
        </Link>
      </section>
    </div>
  );
}
