"use client";

import { useState, useEffect } from "react";
import { channelService, ChannelResponse } from "@/services/channel.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { Plus, Globe, MessageSquare, Loader2 } from "lucide-react";

import { ChannelCard } from "./components/webwidget/ChannelCard";
import { WidgetModalForm, type PreChatFormMode } from "./components/webwidget/WidgetModalForm";
import { CodeSnippetModal } from "./components/webwidget/CodeSnippetModal";

function toPreChatMode(value: unknown): PreChatFormMode {
    return value === "OFF" || value === "REQUIRED" ? value : "OPTIONAL";
}

export function WebWidgetSettings() {
    const user = useAuthStore((state) => state.user);
    const tenantId = user?.lastActiveTenantId;

    const [channels, setChannels] = useState<ChannelResponse[]>([]);
    const [isLoading, setIsLoading] = useState(true);

    // State Modal & Action Target
    const [isModalOpen, setIsModalOpen] = useState(false);
    const [editingChannel, setEditingChannel] = useState<ChannelResponse | null>(null);
    const [selectedSnippetChannel, setSelectedSnippetChannel] = useState<ChannelResponse | null>(null);
    const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);

    useEffect(() => {
        if (tenantId) {
            loadChannels();
        }
    }, [tenantId]);

    const loadChannels = async () => {
        try {
            setIsLoading(true);
            if (!tenantId) return;
            const data = await channelService.getWebWidgetChannelsByTenant(tenantId);
            setChannels(data);
        } catch (err: any) {
            console.error("Failed to load Web Widget channels:", err);
        } finally {
            setIsLoading(false);
        }
    };

    const handleToggleStatus = async (id: string) => {
        try {
            const updated = await channelService.toggleChannelStatus(id);
            setChannels((prev) => prev.map((c) => (c.id === id ? updated : c)));
            const isNowActive = updated.isActive ?? (updated as any).active;
            toast.success(isNowActive ? "Web Widget channel enabled." : "Web Widget channel paused.");
        } catch (err: any) {
            console.error("Failed to toggle channel status:", err);
            toast.error("Failed to update channel status.");
        }
    };

    const handleOpenCreateModal = () => {
        setEditingChannel(null);
        setIsModalOpen(true);
    };

    const handleOpenEditModal = (ch: ChannelResponse) => {
        setEditingChannel(ch);
        setIsModalOpen(true);
    };

    const handleSaveChannel = async (formData: {
        displayName: string;
        title: string;
        domain?: string;
        targetInboxId?: string;
        primaryColor: string;
        logoUrl: string;
        welcomeMessage: string;
        preChatForm: PreChatFormMode;
    }) => {
        if (editingChannel) {
            const updatedChannel = await channelService.updateChannel(editingChannel.id, {
                displayName: formData.displayName,
                domain: formData.domain,
                targetInboxId: formData.targetInboxId,
                config: {
                    title: formData.title,
                    domain: formData.domain,
                    targetInboxId: formData.targetInboxId,
                    primaryColor: formData.primaryColor,
                    logoUrl: formData.logoUrl,
                    welcomeMessage: formData.welcomeMessage,
                    preChatForm: formData.preChatForm,
                },
            });

            setChannels((prev) => prev.map((c) => (c.id === editingChannel.id ? updatedChannel : c)));
            toast.success("Web Widget configuration updated.");
        } else {
            const createdChannel = await channelService.createChannel({
                tenantId: tenantId,
                channelType: "WEB_WIDGET",
                displayName: formData.displayName,
                domain: formData.domain,
                targetInboxId: formData.targetInboxId,
                config: {
                    title: formData.title,
                    domain: formData.domain,
                    targetInboxId: formData.targetInboxId,
                    primaryColor: formData.primaryColor,
                    logoUrl: formData.logoUrl,
                    welcomeMessage: formData.welcomeMessage,
                    preChatForm: formData.preChatForm,
                },
            });

            setChannels([createdChannel, ...channels]);
            toast.success("Web Widget channel created.");
        }
        setIsModalOpen(false);
        setEditingChannel(null);
    };

    const handleConfirmDelete = async () => {
        if (!deleteTargetId) return;
        try {
            await channelService.deleteChannel(deleteTargetId);
            setChannels((prev) => prev.filter((c) => c.id !== deleteTargetId));
            toast.success("Web Widget channel deleted.");
        } catch (err: any) {
            console.error("Failed to delete channel:", err);
            toast.error("Failed to delete channel. Please try again.");
        } finally {
            setDeleteTargetId(null);
        }
    };

    return (
        <div className="p-8 max-w-6xl space-y-6 text-white">
            {/* Page header */}
            <div className="flex items-center justify-between">
                <div>
                    <h2 className="text-xl font-bold tracking-tight text-white flex items-center gap-2">
                        <span>Web Widget Channels</span>
                    </h2>
                    <p className="text-xs text-slate-400 mt-1">
                        Customize branding, colors, logo, and embed a live chat widget on your website.
                    </p>
                </div>
                <button
                    type="button"
                    onClick={handleOpenCreateModal}
                    className="px-4 py-2 bg-orange-500 hover:bg-orange-600 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-orange-500/20 active:scale-95 cursor-pointer shrink-0"
                >
                    <Plus className="w-4 h-4" />
                    <span>New Web Widget</span>
                </button>
            </div>

            {/* Channel list */}
            {isLoading ? (
                <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
                    <Loader2 className="w-6 h-6 animate-spin text-orange-500" />
                    <span>Loading Web Widget channels...</span>
                </div>
            ) : channels.length === 0 ? (
                <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
                    <div className="mx-auto w-12 h-12 rounded-2xl bg-orange-500/10 border border-orange-500/20 flex items-center justify-center text-orange-400">
                        <MessageSquare className="w-6 h-6" />
                    </div>
                    <p className="text-sm text-slate-200 font-medium">No Web Widget channels created yet</p>
                    <p className="text-xs text-slate-500 max-w-sm mx-auto">
                        Create your first Web Widget channel to chat with and support visitors directly on your website.
                    </p>
                    <button
                        type="button"
                        onClick={handleOpenCreateModal}
                        className="mt-2 px-4 py-2 bg-orange-500 hover:bg-orange-600 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer"
                    >
                        <Plus className="w-4 h-4" />
                        <span>Create First Channel</span>
                    </button>
                </div>
            ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                    {channels.map((ch) => (
                        <ChannelCard
                            key={ch.id}
                            channel={ch}
                            onToggleStatus={handleToggleStatus}
                            onEdit={handleOpenEditModal}
                            onShowSnippet={setSelectedSnippetChannel}
                            onDelete={setDeleteTargetId}
                        />
                    ))}
                </div>
            )}

            {/* Channel configuration modal */}
            <WidgetModalForm
                key={editingChannel ? editingChannel.id : "create"}
                isOpen={isModalOpen}
                editingChannelId={editingChannel ? editingChannel.id : null}
                initialDisplayName={editingChannel?.displayName || ""}
                initialTitle={String(editingChannel?.config?.title || "Customer Support")}
                initialDomain={String(editingChannel?.config?.domain || "")}
                initialTargetInboxId={String(editingChannel?.config?.targetInboxId || "")}
                initialPrimaryColor={String(editingChannel?.config?.primaryColor || "#f97316")}
                initialLogoUrl={String(editingChannel?.config?.logoUrl || "")}
                initialWelcomeMessage={String(editingChannel?.config?.welcomeMessage || "Hello! How can we help you?")}
                initialPreChatForm={toPreChatMode(editingChannel?.config?.preChatForm)}
                onClose={() => setIsModalOpen(false)}
                onSaveSuccess={handleSaveChannel}
            />

            {/* Embed snippet & Customer Verification modal */}
            <CodeSnippetModal
                snippet={selectedSnippetChannel?.embedScriptSnippet ?? null}
                channelId={selectedSnippetChannel?.id ?? null}
                tenantId={selectedSnippetChannel?.tenantId ?? tenantId ?? null}
                onClose={() => setSelectedSnippetChannel(null)}
            />

            {/* Delete channel confirmation modal */}
            <ConfirmModal
                isOpen={!!deleteTargetId}
                title="Delete Channel?"
                description="This action will remove the channel from the system and stop receiving messages from the Web Widget. Are you sure you want to continue?"
                confirmText="Delete Channel"
                cancelText="Cancel"
                variant="danger"
                onClose={() => setDeleteTargetId(null)}
                onConfirm={handleConfirmDelete}
            />
        </div>
    );
}
