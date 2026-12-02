"use client";

import { useState, useEffect, useCallback } from "react";
import { channelService, ChannelConfig, ChannelResponse, TelegramConnectionResponse } from "@/services/channel.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { Plus, Send, Loader2 } from "lucide-react";

import { TelegramChannelCard } from "./components/TelegramChannelCard";
import { TelegramModalForm } from "./components/TelegramModalForm";

/** Lấy lý do thất bại nguyên văn từ backend thay vì nuốt bằng câu chung chung. */
function describeError(err: unknown, fallback: string): string {
    const axiosBody = (err as { response?: { data?: unknown } })?.response?.data;
    const reason = typeof axiosBody === "string" ? axiosBody : (err as { message?: string })?.message;
    return typeof reason === "string" && reason.trim() ? reason : fallback;
}

export function TelegramSettings() {
    const user = useAuthStore((state) => state.user);
    const tenantId = user?.lastActiveTenantId;

    const [channels, setChannels] = useState<ChannelResponse[]>([]);
    const [isLoading, setIsLoading] = useState(true);

    // Trạng thái webhook tra theo từng kênh, vì mỗi bot có webhook riêng.
    const [connections, setConnections] = useState<Record<string, TelegramConnectionResponse>>({});
    const [checkingIds, setCheckingIds] = useState<string[]>([]);

    const [isModalOpen, setIsModalOpen] = useState(false);
    const [editingChannel, setEditingChannel] = useState<ChannelResponse | null>(null);
    const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);

    const markChecking = (id: string, checking: boolean) => {
        setCheckingIds((prev) => (checking ? [...prev, id] : prev.filter((item) => item !== id)));
    };

    const loadConnection = useCallback(async (channelId: string) => {
        setCheckingIds((prev) => [...prev, channelId]);
        try {
            const status = await channelService.getTelegramConnection(channelId);
            setConnections((prev) => ({ ...prev, [channelId]: status }));
        } catch (err) {
            // Không toast: kiểm tra trạng thái chạy ngầm cho từng kênh, hỏng thì card
            // tự hiển thị "chưa kiểm tra được".
            console.error("Failed to check Telegram connection:", err);
        } finally {
            markChecking(channelId, false);
        }
    }, []);

    const loadChannels = useCallback(async () => {
        if (!tenantId) return;
        try {
            const data = await channelService.getChannelsByType(tenantId, "TELEGRAM");
            setChannels(data);
            data.forEach((channel) => loadConnection(channel.id));
        } catch (err) {
            console.error("Failed to load Telegram channels:", err);
            toast.error("Failed to load Telegram channels.");
        } finally {
            setIsLoading(false);
        }
    }, [tenantId, loadConnection]);

    useEffect(() => {
        loadChannels();
    }, [loadChannels]);

    const handleToggleStatus = async (id: string) => {
        try {
            const updated = await channelService.toggleChannelStatus(id);
            setChannels((prev) => prev.map((c) => (c.id === id ? updated : c)));
            const isNowActive = updated.isActive ?? (updated as { active?: boolean }).active;
            toast.success(isNowActive ? "Telegram channel enabled." : "Telegram channel paused.");
            loadConnection(id);
        } catch (err: any) {
            console.error("Failed to toggle channel status:", err);
            toast.error(describeError(err, "Failed to update channel status."));
        }
    };

    const handleReconnect = async (id: string) => {
        markChecking(id, true);
        try {
            const status = await channelService.reconnectTelegram(id);
            setConnections((prev) => ({ ...prev, [id]: status }));
            toast.success(status.connected ? "Webhook reconnected successfully." : "Request sent, but webhook is not ready yet.");
            if (tenantId) {
                const data = await channelService.getChannelsByType(tenantId, "TELEGRAM");
                setChannels(data);
            }
        } catch (err: any) {
            console.error("Failed to reconnect Telegram:", err);
            toast.error(describeError(err, "Failed to reconnect webhook."));
        } finally {
            markChecking(id, false);
        }
    };

    const handleOpenCreateModal = () => {
        setEditingChannel(null);
        setIsModalOpen(true);
    };

    const handleOpenEditModal = (channel: ChannelResponse) => {
        setEditingChannel(channel);
        setIsModalOpen(true);
    };

    const handleSaveChannel = async (formData: {
        displayName: string;
        botToken: string;
        targetInboxId: string;
    }) => {
        if (editingChannel) {
            const config: Record<string, string> = {};
            if (formData.botToken) config.botToken = formData.botToken;
            if (formData.targetInboxId) config.targetInboxId = formData.targetInboxId;

            const updated = await channelService.updateChannel(editingChannel.id, {
                displayName: formData.displayName,
                targetInboxId: formData.targetInboxId,
                config,
            });
            setChannels((prev) => prev.map((c) => (c.id === editingChannel.id ? updated : c)));
            toast.success("Telegram channel updated.");
            loadConnection(editingChannel.id);
        } else {
            const created = await channelService.createChannel({
                tenantId,
                channelType: "TELEGRAM",
                displayName: formData.displayName,
                targetInboxId: formData.targetInboxId,
                config: {
                    botToken: formData.botToken,
                    targetInboxId: formData.targetInboxId,
                },
            });
            setChannels((prev) => [created, ...prev]);
            toast.success("Telegram bot connected successfully.");
            loadConnection(created.id);
        }
        setIsModalOpen(false);
        setEditingChannel(null);
    };

    const handleConfirmDelete = async () => {
        if (!deleteTargetId) return;
        try {
            await channelService.deleteChannel(deleteTargetId);
            setChannels((prev) => prev.filter((c) => c.id !== deleteTargetId));
            toast.success("Telegram channel deleted.");
        } catch (err: any) {
            console.error("Failed to delete channel:", err);
            toast.error(describeError(err, "Failed to delete channel. Please try again."));
        } finally {
            setDeleteTargetId(null);
        }
    };

    const editingConfig = (editingChannel?.config ?? {}) as ChannelConfig;

    return (
        <div className="p-8 w-full space-y-6 text-white">
            <div className="flex items-center justify-between">
                <div>
                    <h2 className="text-xl font-bold tracking-tight text-white">Telegram Channels</h2>
                    <p className="text-xs text-slate-400 mt-1">
                        Connect multiple Telegram bots at once. Customer messages sent to your bot arrive directly in
                        your Inbox, and your replies are sent back through the same bot.
                    </p>
                </div>
                <button
                    type="button"
                    onClick={handleOpenCreateModal}
                    className="px-4 py-2 bg-sky-500 hover:bg-sky-600 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-sky-500/20 active:scale-95 cursor-pointer shrink-0"
                >
                    <Plus className="w-4 h-4" />
                    <span>Connect New Bot</span>
                </button>
            </div>

            {isLoading ? (
                <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
                    <Loader2 className="w-6 h-6 animate-spin text-sky-500" />
                    <span>Loading Telegram channels...</span>
                </div>
            ) : channels.length === 0 ? (
                <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
                    <div className="mx-auto w-12 h-12 rounded-2xl bg-sky-500/10 border border-sky-500/20 flex items-center justify-center text-sky-400">
                        <Send className="w-6 h-6" />
                    </div>
                    <p className="text-sm text-slate-200 font-medium">No Telegram bots connected yet</p>
                    <p className="text-xs text-slate-500 max-w-sm mx-auto leading-relaxed">
                        Send <span className="font-mono text-slate-400">/newbot</span> to{" "}
                        <span className="font-mono text-slate-400">@BotFather</span> on Telegram to create a bot, then
                        paste the token here.
                    </p>
                    <button
                        type="button"
                        onClick={handleOpenCreateModal}
                        className="mt-2 px-4 py-2 bg-sky-500 hover:bg-sky-600 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer"
                    >
                        <Plus className="w-4 h-4" />
                        <span>Connect First Bot</span>
                    </button>
                </div>
            ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
                    {channels.map((channel) => (
                        <TelegramChannelCard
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

            <TelegramModalForm
                key={editingChannel ? editingChannel.id : "create"}
                isOpen={isModalOpen}
                editingChannelId={editingChannel ? editingChannel.id : null}
                initialDisplayName={editingChannel?.displayName || ""}
                initialTargetInboxId={editingConfig.targetInboxId || ""}
                maskedBotToken={editingConfig.botToken}
                botUsername={editingConfig.botUsername}
                onClose={() => {
                    setIsModalOpen(false);
                    setEditingChannel(null);
                }}
                onSaveSuccess={handleSaveChannel}
            />

            <ConfirmModal
                isOpen={!!deleteTargetId}
                title="Delete Telegram Channel?"
                description="This will remove the webhook from the bot and delete the channel. The bot will stop receiving messages in your Inbox. Are you sure you want to continue?"
                confirmText="Delete Channel"
                cancelText="Cancel"
                variant="danger"
                onClose={() => setDeleteTargetId(null)}
                onConfirm={handleConfirmDelete}
            />
        </div>
    );
}
