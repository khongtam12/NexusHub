"use client";

import { useCallback, useEffect, useState } from "react";
import { channelService, ChannelConfig, ChannelResponse, FacebookConnectionResponse } from "@/services/channel.service";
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

  const startFacebookOAuth = async (targetInboxId: string) => {
    const popupOrigin = window.location.origin;
    const { authorizationUrl } = await channelService.startFacebookOAuth({ targetInboxId, popupOrigin });

    await new Promise<void>((resolve, reject) => {
      const timeout = window.setTimeout(() => {
        window.removeEventListener("message", handleMessage);
        reject(new Error("Facebook OAuth timed out."));
      }, 120_000);

      function handleMessage(event: MessageEvent) {
        const data = event.data as { type?: string; ok?: boolean; message?: string };
        if (data?.type !== "nexushub.facebook.oauth") return;
        window.clearTimeout(timeout);
        window.removeEventListener("message", handleMessage);
        if (data.ok) {
          toast.success(data.message || "Facebook Page connected.");
          resolve();
        } else {
          reject(new Error(data.message || "Facebook OAuth failed."));
        }
      }

      window.addEventListener("message", handleMessage);
      const popup = window.open(authorizationUrl, "nexushub-facebook-oauth", "width=640,height=760");
      if (!popup) {
        window.clearTimeout(timeout);
        window.removeEventListener("message", handleMessage);
        reject(new Error("Popup was blocked. Please allow popups and try again."));
      }
    });

    await loadChannels();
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
    </div>
  );
}
