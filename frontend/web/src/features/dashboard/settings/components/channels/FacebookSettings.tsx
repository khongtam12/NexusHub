"use client";

import { useCallback, useEffect, useState } from "react";
import { channelService, ChannelConfig, ChannelResponse, FacebookConnectionResponse, FacebookOAuthPageSelection } from "@/services/channel.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { Loader2, MessageCircle, Plus } from "lucide-react";
import { FacebookChannelCard } from "./components/FacebookChannelCard";
import { FacebookModalForm } from "./components/FacebookModalForm";

function describeError(err: unknown, fallback: string): string {
  const body = (err as { response?: { data?: unknown } })?.response?.data;
  const reason = typeof body === "string" ? body : (err as { message?: string })?.message;
  return typeof reason === "string" && reason.trim() ? reason : fallback;
}

export function FacebookSettings() {
  const user = useAuthStore((state) => state.user);
  const tenantId = user?.lastActiveTenantId;

  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [connections, setConnections] = useState<Record<string, FacebookConnectionResponse>>({});
  const [checkingIds, setCheckingIds] = useState<string[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [editingChannel, setEditingChannel] = useState<ChannelResponse | null>(null);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);
  const [pageSelection, setPageSelection] = useState<FacebookOAuthPageSelection | null>(null);
  const [reconnectChannelId, setReconnectChannelId] = useState<string | null>(null);
  const [selectedPageId, setSelectedPageId] = useState("");
  const [isConnectingPage, setIsConnectingPage] = useState(false);
  const [pageSearch, setPageSearch] = useState("");

  const markChecking = (id: string, checking: boolean) => {
    setCheckingIds((prev) => (checking ? [...prev, id] : prev.filter((item) => item !== id)));
  };

  const loadConnection = useCallback(async (channelId: string) => {
    markChecking(channelId, true);
    try {
      const status = await channelService.getFacebookConnection(channelId);
      setConnections((prev) => ({ ...prev, [channelId]: status }));
    } catch (err) {
      console.error("Failed to load Facebook connection:", err);
    } finally {
      markChecking(channelId, false);
    }
  }, []);

  const loadChannels = useCallback(async () => {
    if (!tenantId) return;
    try {
      const data = await channelService.getChannelsByType(tenantId, "FB_MESSENGER");
      setChannels(data);
      data.forEach((channel) => loadConnection(channel.id));
    } catch (err) {
      console.error("Failed to load Facebook channels:", err);
      toast.error("Could not load Facebook channels.");
    } finally {
      setIsLoading(false);
    }
  }, [tenantId, loadConnection]);

  useEffect(() => {
    loadChannels();
  }, [loadChannels]);

  const handleOpenCreateModal = () => {
    setEditingChannel(null);
    setIsModalOpen(true);
  };

  const handleOpenEditModal = (channel: ChannelResponse) => {
    setEditingChannel(channel);
    setIsModalOpen(true);
  };

  const handleToggleStatus = async (id: string) => {
    try {
      const updated = await channelService.toggleChannelStatus(id);
      setChannels((prev) => prev.map((channel) => (channel.id === id ? updated : channel)));
      toast.success("Facebook channel status updated.");
      loadConnection(id);
    } catch (err) {
      toast.error(describeError(err, "Could not update Facebook channel status."));
    }
  };

  const handleSaveChannel = async (formData: {
    displayName: string;
    pageAccessToken: string;
    pageId: string;
    appSecret: string;
    verifyToken: string;
    targetInboxId: string;
  }) => {
    if (editingChannel) {
      const config: ChannelConfig = {};
      if (formData.targetInboxId) config.targetInboxId = formData.targetInboxId;

      const updated = await channelService.updateChannel(editingChannel.id, {
        displayName: formData.displayName,
        targetInboxId: formData.targetInboxId,
        config,
      });
      setChannels((prev) => prev.map((channel) => (channel.id === editingChannel.id ? updated : channel)));
      toast.success("Facebook channel updated.");
      loadConnection(editingChannel.id);
    } else {
      await startFacebookOAuth(formData.targetInboxId);
    }
    setIsModalOpen(false);
    setEditingChannel(null);
  };

  const startFacebookOAuth = async (targetInboxId: string, reconnectId?: string) => {
    const popupOrigin = window.location.origin;
    const { authorizationUrl } = reconnectId
      ? await channelService.startFacebookReconnectOAuth(reconnectId, { popupOrigin })
      : await channelService.startFacebookOAuth({ targetInboxId, popupOrigin });

    await new Promise<void>((resolve, reject) => {
      let popup: Window | null = null;
      let popupWatch: number | undefined;
      const cleanup = () => {
        window.clearTimeout(timeout);
        if (popupWatch) window.clearInterval(popupWatch);
        window.removeEventListener("message", handleMessage);
      };
      const timeout = window.setTimeout(() => {
        cleanup();
        reject(new Error("Facebook OAuth timed out."));
      }, 120_000);

      function handleMessage(event: MessageEvent) {
        const apiBaseUrl = process.env.NEXT_PUBLIC_API_URL;
        if (apiBaseUrl && event.origin !== new URL(apiBaseUrl, window.location.origin).origin) return;
        const data = event.data as { type?: string; ok?: boolean; message?: string; selectionToken?: string; pages?: FacebookOAuthPageSelection["pages"] };
        if (data?.type !== "nexushub.facebook.oauth") return;
        cleanup();
        const reconnectPageId = reconnectId
          ? String((channels.find((channel) => channel.id === reconnectId)?.config as ChannelConfig | undefined)?.pageId || "")
          : "";
        const availablePages = data.pages?.filter((page) => reconnectId ? page.id === reconnectPageId : (page.connectionStatus === "AVAILABLE" || !page.connectionStatus)) ?? [];
        if (data.ok && data.selectionToken && data.pages?.length) {
          setPageSelection({ selectionToken: data.selectionToken, pages: data.pages });
          setSelectedPageId(availablePages[0]?.id ?? "");
          setReconnectChannelId(reconnectId ?? null);
          resolve();
        } else if (data.ok) {
          toast.success(data.message || "Facebook Page connected.");
          resolve();
        } else {
          reject(new Error(data.message || "Facebook OAuth failed."));
        }
      }

      window.addEventListener("message", handleMessage);
      popup = window.open(authorizationUrl, "nexushub-facebook-oauth", "width=640,height=760");
      if (!popup) {
        cleanup();
        reject(new Error("Popup was blocked. Please allow popups and try again."));
        return;
      }
      popupWatch = window.setInterval(() => {
        if (popup?.closed) {
          cleanup();
          reject(new Error("Facebook sign-in was closed before it completed."));
        }
      }, 500);
    });

    await loadChannels();
  };

  const connectSelectedFacebookPage = async () => {
    if (!pageSelection || !selectedPageId) return;
    setIsConnectingPage(true);
    try {
      if (reconnectChannelId) {
        const updated = await channelService.reconnectFacebookSelectedPage(reconnectChannelId, pageSelection.selectionToken, selectedPageId);
        setChannels((prev) => prev.map((channel) => channel.id === updated.id ? updated : channel));
        await loadConnection(reconnectChannelId);
        toast.success("Facebook credentials refreshed. Existing conversations are unchanged.");
      } else {
        await channelService.connectFacebookSelectedPage(pageSelection.selectionToken, selectedPageId);
        toast.success("Facebook Page connected.");
      }
      setPageSelection(null);
      setSelectedPageId("");
      setReconnectChannelId(null);
      setPageSearch("");
      await loadChannels();
    } catch (err) {
      toast.error(describeError(err, "Could not connect the selected Facebook Page."));
    } finally {
      setIsConnectingPage(false);
    }
  };

  const handleReconnect = async (channel: ChannelResponse) => {
    try {
      await startFacebookOAuth(String((channel.config as ChannelConfig).targetInboxId || ""), channel.id);
    } catch (err) {
      setReconnectChannelId(null);
      toast.error(describeError(err, "Could not start Facebook reconnect."));
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTargetId) return;
    try {
      await channelService.deleteChannel(deleteTargetId);
      setChannels((prev) => prev.filter((channel) => channel.id !== deleteTargetId));
      toast.success("Facebook channel deleted.");
    } catch (err) {
      toast.error(describeError(err, "Could not delete Facebook channel."));
    } finally {
      setDeleteTargetId(null);
    }
  };

  const editingConfig = (editingChannel?.config ?? {}) as ChannelConfig;

  return (
    <div className="p-8 w-full space-y-6 text-white">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-xl font-bold tracking-tight text-white">Facebook Messenger</h2>
          <p className="text-xs text-slate-400 mt-1">
            Connect Fanpages with Facebook OAuth and receive Messenger conversations in Inbox.
          </p>
        </div>
        <button
          type="button"
          onClick={handleOpenCreateModal}
          className="px-4 py-2 bg-blue-500 hover:bg-blue-600 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-blue-500/20 active:scale-95 cursor-pointer"
        >
          <Plus className="w-4 h-4" />
          <span>Add Facebook Channel</span>
        </button>
      </div>

      {isLoading ? (
        <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
          <Loader2 className="w-6 h-6 animate-spin text-blue-500" />
          <span>Loading Facebook channels...</span>
        </div>
      ) : channels.length === 0 ? (
        <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
          <div className="mx-auto w-12 h-12 rounded-2xl bg-blue-500/10 border border-blue-500/20 flex items-center justify-center text-blue-400">
            <MessageCircle className="w-6 h-6" />
          </div>
          <p className="text-sm text-slate-200 font-medium">No Facebook page connected yet</p>
          <p className="text-xs text-slate-500 max-w-sm mx-auto leading-relaxed">
            Use one-click OAuth to grant Page messaging permissions and let NexusHub create the channel automatically.
          </p>
          <button
            type="button"
            onClick={handleOpenCreateModal}
            className="mt-2 px-4 py-2 bg-blue-500 hover:bg-blue-600 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            <span>Connect First Page</span>
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
          {channels.map((channel) => (
            <FacebookChannelCard
              key={channel.id}
              channel={channel}
              connection={connections[channel.id]}
              isCheckingConnection={checkingIds.includes(channel.id)}
              onToggleStatus={handleToggleStatus}
              onEdit={handleOpenEditModal}
              onReconnect={handleReconnect}
              onDelete={setDeleteTargetId}
            />
          ))}
        </div>
      )}

      <FacebookModalForm
        key={editingChannel ? editingChannel.id : "create"}
        isOpen={isModalOpen}
        editingChannelId={editingChannel ? editingChannel.id : null}
        initialDisplayName={editingChannel?.displayName || ""}
        initialTargetInboxId={editingConfig.targetInboxId || ""}
        initialPageId={editingConfig.pageId || ""}
        initialVerifyToken={editingConfig.verifyToken || ""}
        onClose={() => {
          setIsModalOpen(false);
          setEditingChannel(null);
        }}
        onSaveSuccess={handleSaveChannel}
      />

      <ConfirmModal
        isOpen={!!deleteTargetId}
        title="Delete Facebook channel?"
        description="Inbound messages from this Fanpage will no longer be saved to Inbox. Remove the webhook subscription in Meta Developers if needed."
        confirmText="Delete Channel"
        cancelText="Cancel"
        variant="danger"
        onClose={() => setDeleteTargetId(null)}
        onConfirm={handleConfirmDelete}
      />

      {pageSelection && (
        <div className="fixed inset-0 z-[60] flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm">
          <div className="w-full max-w-md rounded-2xl border border-slate-800 bg-[#14151b] p-6 shadow-2xl">
            <div className="mb-1 flex items-center gap-2 text-sm font-bold text-white">
              <MessageCircle className="h-4 w-4 text-blue-400" />
              Choose Facebook Page
            </div>
            <p className="mb-4 text-xs leading-relaxed text-slate-400">
              {reconnectChannelId
                ? "Sign in again to refresh this Page's access token. The Page, Inbox and existing conversations will be kept."
                : "Select the Fanpage to connect. Its access token stays on the server and is never shown here."}
            </p>
            {pageSelection.pages.length >= 5 && (
              <input value={pageSearch} onChange={(event) => setPageSearch(event.target.value)} placeholder="Search Page name or ID"
                className="mb-3 w-full rounded-xl border border-slate-800 bg-[#090a0d] px-3 py-2 text-xs text-white outline-none focus:border-blue-500" />
            )}
            <div className="space-y-2">
              {pageSelection.pages.filter((page) => {
                const query = pageSearch.trim().toLowerCase();
                return !query || page.name?.toLowerCase().includes(query) || page.id.includes(query);
              }).map((page) => {
                const expectedPageId = reconnectChannelId
                  ? String((channels.find((channel) => channel.id === reconnectChannelId)?.config as ChannelConfig | undefined)?.pageId || "")
                  : "";
                const disabled = reconnectChannelId ? page.id !== expectedPageId : Boolean(page.connectionStatus && page.connectionStatus !== "AVAILABLE");
                return <label key={page.id} className={`flex items-center gap-3 rounded-xl border p-3 transition ${disabled ? "cursor-not-allowed border-slate-800 opacity-55" : "cursor-pointer"} ${selectedPageId === page.id ? "border-blue-500 bg-blue-500/10" : "border-slate-800 hover:border-slate-600"}`}>
                  <input type="radio" name="facebook-page" value={page.id} checked={selectedPageId === page.id}
                    disabled={disabled}
                    onChange={() => setSelectedPageId(page.id)} className="accent-blue-500" />
                  <span className="min-w-0">
                    <span className="block truncate text-sm font-semibold text-white">{page.name || "Unnamed Facebook Page"}</span>
                    <span className="block font-mono text-[11px] text-slate-500">{page.id}</span>
                    {!disabled && page.reason && <span className="mt-1 block text-[11px] text-amber-300">{page.reason}</span>}
                  </span>
                </label>;
              })}
            </div>
            <div className="mt-5 flex gap-2">
              <button type="button" disabled={isConnectingPage} onClick={() => { setPageSelection(null); setSelectedPageId(""); setReconnectChannelId(null); setPageSearch(""); }}
                className="flex-1 rounded-xl bg-slate-800 py-2.5 text-xs font-medium text-slate-200 hover:bg-slate-700 disabled:opacity-50">Cancel</button>
              <button type="button" disabled={isConnectingPage || !selectedPageId} onClick={connectSelectedFacebookPage}
                className="flex flex-1 items-center justify-center gap-2 rounded-xl bg-blue-500 py-2.5 text-xs font-semibold text-white hover:bg-blue-600 disabled:opacity-50">
                {isConnectingPage && <Loader2 className="h-3.5 w-3.5 animate-spin" />} {reconnectChannelId ? "Refresh connection" : "Connect Page"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
