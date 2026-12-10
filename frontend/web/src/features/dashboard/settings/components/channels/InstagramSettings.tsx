"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useRef, useState } from "react";
import {
  channelService,
  type ChannelConfig,
  type ChannelResponse,
  type InstagramConnectionResponse,
} from "@/services/channel.service";
import { conversationService, type TeamInboxItem } from "@/services/conversation.service";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { InstagramBrandIcon } from "@/components/icons/channel-brand-icons";
import {
  Check,
  ChevronDown,
  Inbox,
  Loader2,
  Plus,
  RefreshCw,
  Settings,
  Trash2,
  X,
} from "lucide-react";

function describeError(err: unknown, fallback: string): string {
  const body = (err as { response?: { data?: unknown } })?.response?.data;
  const reason = typeof body === "string" ? body : (err as { message?: string })?.message;
  return typeof reason === "string" && reason.trim() ? reason : fallback;
}

function formatRelativeTime(epochSeconds?: number | null): string | null {
  if (!epochSeconds) return null;
  const minutes = Math.floor((Date.now() - epochSeconds * 1000) / 60000);
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes} minutes ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} hours ago`;
  return `${Math.floor(hours / 24)} days ago`;
}

interface InstagramChannelCardProps {
  channel: ChannelResponse;
  connection?: InstagramConnectionResponse;
  inboxName: string;
  isCheckingConnection: boolean;
  isStartingOAuth: boolean;
  onToggleStatus: (id: string) => void;
  onEdit: (channel: ChannelResponse) => void;
  onReconnect: (channelId: string) => void;
  onDelete: (id: string) => void;
}

function InstagramChannelCard({
  channel,
  connection,
  inboxName,
  isCheckingConnection,
  isStartingOAuth,
  onToggleStatus,
  onEdit,
  onReconnect,
  onDelete,
}: InstagramChannelCardProps) {
  const timezone = useWorkspaceTimezone();
  const cfg = (channel.config ?? {}) as Record<string, unknown>;
  const isChannelActive = channel.isActive ?? (channel as { active?: boolean }).active ?? true;
  const username = connection?.username || (typeof cfg.username === "string" ? cfg.username : "");
  const igUserId = connection?.igUserId || (typeof cfg.igUserId === "string" ? cfg.igUserId : "");
  const needsReconnect = connection?.status === "RECONNECT_REQUIRED";
  const shouldShowNotice =
    isCheckingConnection || needsReconnect || Boolean(connection?.lastInboundError);

  const [isStatusMenuOpen, setIsStatusMenuOpen] = useState(false);
  const [pendingStatus, setPendingStatus] = useState<boolean | null>(null);
  const statusMenuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!isStatusMenuOpen) return;
    const handleClickOutside = (event: MouseEvent) => {
      if (statusMenuRef.current && !statusMenuRef.current.contains(event.target as Node)) {
        setIsStatusMenuOpen(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, [isStatusMenuOpen]);

  const handleSelectStatus = (activate: boolean) => {
    setIsStatusMenuOpen(false);
    if (activate === isChannelActive) return;
    setPendingStatus(activate);
  };

  return (
    <div className="p-5 rounded-2xl border border-slate-800/80 bg-[#14151b] space-y-4 shadow-xl hover:border-slate-700/80 transition duration-200">
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-3 min-w-0">
          <div className="w-10 h-10 rounded-xl flex items-center justify-center shrink-0 border border-white/10 bg-gradient-to-tr from-[#f9ce34]/20 via-[#ee2a7b]/25 to-[#6228d7]/25 text-pink-300">
            <InstagramBrandIcon className="w-4 h-4" />
          </div>
          <div className="min-w-0">
            <h3 className="font-semibold text-sm text-white truncate">
              {username ? `@${username}` : channel.displayName}
            </h3>
            <span className="text-[11px] text-slate-500 font-mono block truncate">
              {igUserId ? `IG ${igUserId}` : `ID: ${channel.id}`}
            </span>
          </div>
        </div>

        <div className="relative shrink-0" ref={statusMenuRef}>
          <button
            type="button"
            onClick={() => setIsStatusMenuOpen((prev) => !prev)}
            className={`px-3 py-1 text-xs rounded-full font-medium transition cursor-pointer flex items-center gap-1.5 ${
              isChannelActive
                ? "bg-emerald-500/10 text-emerald-400 border border-emerald-500/30 hover:bg-emerald-500/20"
                : "bg-slate-800 text-slate-400 border border-slate-700 hover:bg-slate-700"
            }`}
          >
            <span className={`w-2 h-2 rounded-full ${isChannelActive ? "bg-emerald-400" : "bg-slate-500"}`} />
            {isChannelActive ? "Active" : "Paused"}
            <ChevronDown className={`w-3 h-3 transition-transform ${isStatusMenuOpen ? "rotate-180" : ""}`} />
          </button>

          {isStatusMenuOpen && (
            <div className="absolute right-0 top-full mt-1.5 w-36 rounded-xl border border-white/10 bg-[#12141a] py-1.5 shadow-[0_24px_60px_rgba(0,0,0,0.7)] z-20">
              {[
                { value: true, label: "Active", dot: "bg-emerald-400" },
                { value: false, label: "Paused", dot: "bg-slate-500" },
              ].map((option) => (
                <button
                  key={String(option.value)}
                  type="button"
                  onClick={() => handleSelectStatus(option.value)}
                  className="flex w-full items-center justify-between gap-2 px-3 py-2 text-xs text-left text-slate-200 hover:bg-white/5 transition cursor-pointer"
                >
                  <span className="flex items-center gap-2">
                    <span className={`w-1.5 h-1.5 rounded-full ${option.dot}`} />
                    {option.label}
                  </span>
                  {isChannelActive === option.value && <Check className="w-3.5 h-3.5 text-pink-400 shrink-0" />}
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      <div className="flex items-center justify-between gap-2 text-[11px] text-slate-400">
        <span className="inline-flex items-center gap-1.5 truncate">
          <Inbox className="w-3.5 h-3.5 text-slate-500 shrink-0" />
          <span className="truncate">{inboxName}</span>
        </span>
        {connection?.tokenExpiresAt && (
          <span className="shrink-0 text-slate-500">Expires {formatWorkspaceTimestamp(new Date(connection.tokenExpiresAt * 1000), timezone, "en-US", { month: "short", day: "numeric", year: "numeric" })}</span>
        )}
      </div>

      {shouldShowNotice && (
        <div className="rounded-xl border border-slate-800/80 bg-[#090a0d] p-3 space-y-2">
          {isCheckingConnection ? (
            <p className="text-[11px] text-slate-400 flex items-center gap-1.5">
              <Loader2 className="w-3 h-3 animate-spin" />
              <span>Checking connection...</span>
            </p>
          ) : (
            <>
              {needsReconnect && (
                <p className="text-[11px] flex items-center gap-1.5 font-medium">
                  <span className="w-1.5 h-1.5 rounded-full bg-amber-400" />
                  <span className="text-amber-400">Reconnect required</span>
                </p>
              )}
              {connection?.lastInboundError && (
                <p className="text-[11px] text-rose-400 leading-relaxed">
                  Last inbound error
                  {formatRelativeTime(connection.lastInboundErrorAt)
                    ? ` (${formatRelativeTime(connection.lastInboundErrorAt)})`
                    : ""}
                  : {connection.lastInboundError}
                </p>
              )}
            </>
          )}
        </div>
      )}

      <div className="flex items-center gap-2 pt-3 border-t border-slate-800/80">
        <button
          type="button"
          onClick={() => onEdit(channel)}
          className="flex-1 py-2 bg-slate-800/80 hover:bg-slate-700 text-xs font-medium rounded-xl transition text-slate-200 flex items-center justify-center gap-1.5 cursor-pointer"
        >
          <Settings className="w-3.5 h-3.5 text-slate-400" />
          <span>Edit</span>
        </button>
        <button
          type="button"
          disabled={isStartingOAuth}
          onClick={() => onReconnect(channel.id)}
          className="px-3 py-2 bg-pink-500/10 hover:bg-pink-500/20 text-pink-300 text-xs font-medium rounded-xl transition border border-pink-500/20 cursor-pointer disabled:opacity-50"
          title="Reconnect Instagram and refresh access credentials"
        >
          <RefreshCw className="w-3.5 h-3.5" />
        </button>
        <button
          type="button"
          onClick={() => onDelete(channel.id)}
          className="px-3 py-2 bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 text-xs font-medium rounded-xl transition border border-rose-500/20 cursor-pointer"
          title="Disconnect Instagram channel"
        >
          <Trash2 className="w-3.5 h-3.5" />
        </button>
      </div>

      <ConfirmModal
        isOpen={pendingStatus !== null}
        onClose={() => setPendingStatus(null)}
        onConfirm={() => {
          onToggleStatus(channel.id);
          setPendingStatus(null);
        }}
        title={pendingStatus ? "Resume Instagram channel?" : "Pause Instagram channel?"}
        description={
          pendingStatus
            ? "This channel will resume receiving Instagram Direct Messages and sending replies."
            : "While paused, incoming Instagram Direct Messages will not be processed by NexusHub."
        }
        confirmText={pendingStatus ? "Resume" : "Pause"}
        variant={pendingStatus ? "info" : "warning"}
      />
    </div>
  );
}

export function InstagramSettings() {
  const tenantId = useActiveWorkspace();

  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [connections, setConnections] = useState<Record<string, InstagramConnectionResponse>>({});
  const [checkingIds, setCheckingIds] = useState<string[]>([]);
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxItem[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isStartingOAuth, setIsStartingOAuth] = useState(false);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [editingChannel, setEditingChannel] = useState<ChannelResponse | null>(null);
  const [formDisplayName, setFormDisplayName] = useState("");
  const [formTargetInboxId, setFormTargetInboxId] = useState("");
  const [isSavingModal, setIsSavingModal] = useState(false);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);

  const markChecking = (id: string, checking: boolean) => {
    setCheckingIds((prev) => (checking ? [...prev, id] : prev.filter((item) => item !== id)));
  };

  const loadConnection = useCallback(async (channelId: string) => {
    markChecking(channelId, true);
    try {
      const status = await channelService.getInstagramConnection(channelId);
      setConnections((prev) => ({ ...prev, [channelId]: status }));
    } catch (err) {
      console.error("Failed to load Instagram connection:", err);
    } finally {
      markChecking(channelId, false);
    }
  }, []);

  const loadChannels = useCallback(async () => {
    if (!tenantId) {
      setChannels([]);
      setIsLoading(false);
      return;
    }
    try {
      const data = await channelService.getChannelsByType(tenantId, "INSTAGRAM");
      setChannels(data);
      data.forEach((channel) => loadConnection(channel.id));
    } catch (err) {
      console.error("Failed to load Instagram channels:", err);
      toast.error("Could not load Instagram channels.");
    } finally {
      setIsLoading(false);
    }
  }, [tenantId, loadConnection]);

  useEffect(() => {
    loadChannels();
  }, [loadChannels]);

  useEffect(() => {
    if (!tenantId) {
      setTeamInboxes([]);
      return;
    }
    conversationService
      .getInboxesByTenant(tenantId)
      .then((data) => setTeamInboxes(Array.isArray(data) ? data : []))
      .catch((err) => console.error("Failed to load team inboxes:", err));
  }, [tenantId]);

  useEffect(() => {
    const onMessage = (event: MessageEvent) => {
      const data = event.data as
        | { type?: string; ok?: boolean; channelId?: string; username?: string; message?: string }
        | undefined;
      if (!data || data.type !== "nexushub.instagram.oauth") return;
      if (data.ok) {
        toast.success(
          data.username ? `Connected Instagram @${data.username}.` : data.message || "Instagram account connected."
        );
        loadChannels();
      } else {
        toast.error(data.message || "Instagram connection was cancelled or failed.");
      }
    };
    window.addEventListener("message", onMessage);
    return () => window.removeEventListener("message", onMessage);
  }, [loadChannels]);

  const openOAuthPopup = (url: string) => {
    const width = 560;
    const height = 720;
    const left = window.screenX + Math.max(0, (window.outerWidth - width) / 2);
    const top = window.screenY + Math.max(0, (window.outerHeight - height) / 2);
    const popup = window.open(
      url,
      "nexushub_instagram_oauth",
      `width=${width},height=${height},left=${left},top=${top},resizable=yes,scrollbars=yes`
    );
    if (!popup) {
      toast.error("Popup was blocked by your browser. Please allow popups for this site.");
    }
  };

  const handleOpenConnectModal = () => {
    setEditingChannel(null);
    setFormDisplayName("");
    setFormTargetInboxId("");
    setIsModalOpen(true);
  };

  const handleOpenEditModal = (channel: ChannelResponse) => {
    const cfg = (channel.config ?? {}) as ChannelConfig;
    setEditingChannel(channel);
    setFormDisplayName(channel.displayName || "");
    setFormTargetInboxId(String(cfg.targetInboxId || ""));
    setIsModalOpen(true);
  };

  const handleModalSubmit = async () => {
    if (editingChannel) {
      if (!formDisplayName.trim()) {
        toast.warning("Please enter a channel name.");
        return;
      }
      try {
        setIsSavingModal(true);
        const config: ChannelConfig = {};
        if (formTargetInboxId) config.targetInboxId = formTargetInboxId;
        const updated = await channelService.updateChannel(editingChannel.id, {
          displayName: formDisplayName.trim(),
          targetInboxId: formTargetInboxId,
          config,
        });
        setChannels((prev) => prev.map((c) => (c.id === editingChannel.id ? updated : c)));
        toast.success("Instagram channel updated.");
        setIsModalOpen(false);
        setEditingChannel(null);
      } catch (err) {
        toast.error(describeError(err, "Could not update Instagram channel."));
      } finally {
        setIsSavingModal(false);
      }
      return;
    }

    try {
      setIsStartingOAuth(true);
      setIsSavingModal(true);
      const { authorizationUrl } = await channelService.startInstagramOAuth({
        targetInboxId: formTargetInboxId || undefined,
        popupOrigin: window.location.origin,
      });
      setIsModalOpen(false);
      openOAuthPopup(authorizationUrl);
    } catch (err) {
      toast.error(describeError(err, "Could not start Instagram login."));
    } finally {
      setIsStartingOAuth(false);
      setIsSavingModal(false);
    }
  };

  const handleReconnectOAuth = async (channelId: string) => {
    try {
      setIsStartingOAuth(true);
      const { authorizationUrl } = await channelService.startInstagramReconnectOAuth(channelId, {
        popupOrigin: window.location.origin,
      });
      openOAuthPopup(authorizationUrl);
    } catch (err) {
      toast.error(describeError(err, "Could not start Instagram reconnect."));
    } finally {
      setIsStartingOAuth(false);
    }
  };

  const handleToggleStatus = async (id: string) => {
    try {
      const updated = await channelService.toggleChannelStatus(id);
      setChannels((prev) => prev.map((c) => (c.id === id ? updated : c)));
      toast.success("Instagram channel status updated.");
      loadConnection(id);
    } catch (err) {
      toast.error(describeError(err, "Could not update Instagram channel status."));
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTargetId) return;
    try {
      setIsDeleting(true);
      await channelService.deleteChannel(deleteTargetId);
      setChannels((prev) => prev.filter((c) => c.id !== deleteTargetId));
      toast.success("Instagram channel disconnected.");
      setDeleteTargetId(null);
    } catch (err) {
      toast.error(describeError(err, "Could not disconnect Instagram channel."));
    } finally {
      setIsDeleting(false);
    }
  };

  const resolveInboxName = (channel: ChannelResponse) => {
    const cfg = (channel.config ?? {}) as ChannelConfig;
    const inboxId = typeof cfg.targetInboxId === "string" ? cfg.targetInboxId : "";
    if (!inboxId) return "Default Inbox";
    const found = teamInboxes.find((inbox) => inbox.id === inboxId);
    return found ? found.name : "Custom Inbox";
  };

  return (
    <div className="p-8 w-full space-y-6 text-white">
      <div className="flex items-center justify-between gap-4">
        <div>
          <h2 className="text-xl font-bold tracking-tight text-white">Instagram</h2>
          <p className="text-xs text-slate-400 mt-1">
            Connect Instagram Professional accounts to receive and reply to Direct Messages in your Inbox.
          </p>
        </div>
        <button
          type="button"
          disabled={isStartingOAuth}
          onClick={handleOpenConnectModal}
          className="px-4 py-2 bg-pink-600 hover:bg-pink-500 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-pink-500/20 active:scale-95 cursor-pointer disabled:opacity-50"
        >
          {isStartingOAuth ? <Loader2 className="w-4 h-4 animate-spin" /> : <Plus className="w-4 h-4" />}
          <span>Add Instagram Channel</span>
        </button>
      </div>

      {isLoading ? (
        <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
          <Loader2 className="w-6 h-6 animate-spin text-pink-500" />
          <span>Loading Instagram channels...</span>
        </div>
      ) : channels.length === 0 ? (
        <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
          <div className="mx-auto w-12 h-12 rounded-2xl bg-pink-500/10 border border-pink-500/20 flex items-center justify-center text-pink-400">
            <InstagramBrandIcon className="w-6 h-6" />
          </div>
          <p className="text-sm text-slate-200 font-medium">No Instagram account connected yet</p>
          <p className="text-xs text-slate-500 max-w-sm mx-auto leading-relaxed">
            Connect an Instagram Professional (Business or Creator) account with Meta OAuth to manage Direct Messages and let Fin AI assist customers.
          </p>
          <button
            type="button"
            disabled={isStartingOAuth}
            onClick={handleOpenConnectModal}
            className="mt-2 px-4 py-2 bg-pink-600 hover:bg-pink-500 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer disabled:opacity-50"
          >
            <Plus className="w-4 h-4" />
            <span>Connect First Account</span>
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
          {channels.map((channel) => (
            <InstagramChannelCard
              key={channel.id}
              channel={channel}
              connection={connections[channel.id]}
              inboxName={resolveInboxName(channel)}
              isCheckingConnection={checkingIds.includes(channel.id)}
              isStartingOAuth={isStartingOAuth}
              onToggleStatus={handleToggleStatus}
              onEdit={handleOpenEditModal}
              onReconnect={handleReconnectOAuth}
              onDelete={setDeleteTargetId}
            />
          ))}
        </div>
      )}

      {isModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center overflow-y-auto bg-black/80 p-4 backdrop-blur-sm">
          <div className="w-full max-w-lg overflow-hidden rounded-2xl border border-slate-800 bg-[#14151b] shadow-2xl">
            <div className="space-y-4 p-6">
              <div className="flex items-center justify-between border-b border-slate-800 pb-3">
                <h3 className="flex items-center gap-2 text-sm font-bold text-white">
                  <InstagramBrandIcon className="h-4 w-4 text-pink-400" />
                  <span>{editingChannel ? "Edit Instagram Channel" : "Connect Instagram"}</span>
                </h3>
                <button
                  type="button"
                  onClick={() => {
                    setIsModalOpen(false);
                    setEditingChannel(null);
                  }}
                  className="cursor-pointer p-1 text-slate-500 hover:text-slate-300"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>

              {editingChannel ? (
                <div>
                  <label className="mb-1 block text-xs text-slate-400">
                    Channel Name <span className="text-rose-400">*</span>
                  </label>
                  <input
                    type="text"
                    value={formDisplayName}
                    onChange={(e) => setFormDisplayName(e.target.value)}
                    placeholder="Instagram Business"
                    className="w-full rounded-xl border border-slate-800 bg-[#090a0d] p-2.5 text-xs text-white outline-none focus:border-pink-500"
                  />
                </div>
              ) : (
                <div className="space-y-3">
                  <div className="rounded-2xl border border-pink-500/20 bg-pink-500/10 p-4 text-xs leading-relaxed text-slate-300">
                    Choose which Team Inbox should receive incoming Instagram Direct Messages, then continue to sign in
                    with Meta and connect your Instagram Professional account.
                  </div>
                  <div className="rounded-2xl border border-amber-500/20 bg-amber-500/[0.06] p-4 space-y-2 text-xs text-slate-300">
                    <p className="font-semibold text-amber-300">Required setup on Instagram mobile app</p>
                    <ol className="list-decimal list-inside space-y-1.5 text-[11px] leading-relaxed text-slate-300/90">
                      <li>
                        Ensure your Instagram account is switched to a <strong className="text-white">Professional (Business or Creator)</strong> account.
                      </li>
                      <li>
                        Open the Instagram app → <strong className="text-white">Tools &amp; profile type</strong> →{" "}
                        <strong className="text-white">Messaging tools</strong> →{" "}
                        <strong className="text-white">Message controls</strong> →{" "}
                        <strong className="text-white">Connected tools</strong>, then turn ON{" "}
                        <strong className="text-amber-200">Allow access to messages</strong>.
                      </li>
                    </ol>
                  </div>
                </div>
              )}

              <div>
                <label className="mb-1 flex items-center gap-1 text-xs text-slate-400">
                  <Inbox className="h-3.5 w-3.5 text-pink-400" />
                  <span>Target Team Inbox</span>
                </label>
                <select
                  value={formTargetInboxId}
                  onChange={(e) => setFormTargetInboxId(e.target.value)}
                  className="w-full rounded-xl border border-slate-800 bg-[#090a0d] p-2.5 text-xs text-white outline-none focus:border-pink-500"
                >
                  <option value="">Default Inbox</option>
                  {teamInboxes.map((inbox) => (
                    <option key={inbox.id} value={inbox.id}>
                      {inbox.name}
                    </option>
                  ))}
                </select>
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => {
                    setIsModalOpen(false);
                    setEditingChannel(null);
                  }}
                  className="cursor-pointer rounded-xl border border-white/10 bg-white/5 px-4 py-2 text-xs font-medium text-slate-300 transition hover:bg-white/10"
                >
                  Cancel
                </button>
                <button
                  type="button"
                  disabled={isSavingModal}
                  onClick={handleModalSubmit}
                  className="inline-flex cursor-pointer items-center gap-1.5 rounded-xl bg-pink-600 px-4 py-2 text-xs font-semibold text-white transition hover:bg-pink-500 disabled:opacity-50"
                >
                  {isSavingModal && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  <span>{editingChannel ? "Save Changes" : "Continue to Meta Login"}</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      <ConfirmModal
        isOpen={Boolean(deleteTargetId)}
        title="Disconnect Instagram account"
        description="New Instagram Direct Messages will no longer arrive in NexusHub. Existing conversation history will be kept."
        confirmText="Disconnect"
        cancelText="Cancel"
        variant="danger"
        isLoading={isDeleting}
        onConfirm={handleConfirmDelete}
        onClose={() => setDeleteTargetId(null)}
      />
    </div>
  );
}
