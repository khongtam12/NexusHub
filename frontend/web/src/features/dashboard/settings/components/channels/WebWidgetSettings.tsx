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

    // Load danh sách kênh từ DB
    useEffect(() => {
        if (tenantId) {
            loadChannels();
        }
    }, [tenantId]);

    const loadChannels = async () => {
        try {
            setIsLoading(true);
            if (!tenantId) return;
            // Endpoint riêng lọc sẵn đúng loại kênh ở phía server và bỏ kênh đã xoá mềm,
            // nên trang này không nhận kèm config của kênh Telegram/Email cùng tenant.
            const data = await channelService.getWebWidgetChannelsByTenant(tenantId);
            setChannels(data);
        } catch (err: any) {
            console.error("Lỗi lấy danh sách kênh:", err);
        } finally {
            setIsLoading(false);
        }
    };

    // Bật / Tắt trạng thái kênh qua API
    const handleToggleStatus = async (id: string) => {
        try {
            const updated = await channelService.toggleChannelStatus(id);
            setChannels((prev) => prev.map((c) => (c.id === id ? updated : c)));
            const isNowActive = updated.isActive ?? (updated as any).active;
            toast.success(isNowActive ? "Đã BẬT kênh kết nối thành công" : "Đã TẮT (tạm dừng) kênh kết nối");
        } catch (err: any) {
            console.error("Lỗi chuyển trạng thái kênh:", err);
            toast.error("Không thể thay đổi trạng thái kênh!");
        }
    };

    // Mở Modal Tạo Mới
    const handleOpenCreateModal = () => {
        setEditingChannel(null);
        setIsModalOpen(true);
    };

    // Mở Modal Chỉnh Sửa
    const handleOpenEditModal = (ch: ChannelResponse) => {
        setEditingChannel(ch);
        setIsModalOpen(true);
    };

    // Xử lý Lưu Kênh (Tạo mới hoặc Cập nhật)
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
            // API Update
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
            toast.success("Đã cập nhật cấu hình kênh thành công");
        } else {
            // API Create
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
            toast.success("Tạo Kênh Web Widget mới thành công");
        }
        setIsModalOpen(false);
        setEditingChannel(null);
    };

    // Xử lý Xóa Kênh
    const handleConfirmDelete = async () => {
        if (!deleteTargetId) return;
        try {
            await channelService.deleteChannel(deleteTargetId);
            setChannels((prev) => prev.filter((c) => c.id !== deleteTargetId));
            toast.success("Đã xóa kênh kết nối thành công");
        } catch (err: any) {
            console.error("Lỗi xóa kênh:", err);
            toast.error("Xóa kênh thất bại, vui lòng thử lại!");
        } finally {
            setDeleteTargetId(null);
        }
    };

    return (
        <div className="p-8 max-w-6xl space-y-6 text-white">
            {/* Header Trang Cấu Hình */}
            <div className="flex items-center justify-between">
                <div>
                    <h2 className="text-xl font-bold tracking-tight text-white flex items-center gap-2">
                        <span>Quản Lý Kênh Web Widget</span>
                    </h2>
                    <p className="text-xs text-slate-400 mt-1">
                        Tự do cấu hình thương hiệu, màu sắc, logo và nhúng bong bóng chat vào website của bạn.
                    </p>
                </div>
                <button
                    type="button"
                    onClick={handleOpenCreateModal}
                    className="px-4 py-2 bg-orange-500 hover:bg-orange-600 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-orange-500/20 active:scale-95 cursor-pointer"
                >
                    <Plus className="w-4 h-4" />
                    <span>Tạo Kênh Web Widget Mới</span>
                </button>
            </div>

            {/* Danh sách Kênh */}
            {isLoading ? (
                <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
                    <Loader2 className="w-6 h-6 animate-spin text-orange-500" />
                    <span>Đang tải danh sách kênh kết nối...</span>
                </div>
            ) : channels.length === 0 ? (
                <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
                    <div className="mx-auto w-12 h-12 rounded-2xl bg-orange-500/10 border border-orange-500/20 flex items-center justify-center text-orange-400">
                        <MessageSquare className="w-6 h-6" />
                    </div>
                    <p className="text-sm text-slate-200 font-medium">Chưa có kênh Web Widget nào được tạo</p>
                    <p className="text-xs text-slate-500 max-w-sm mx-auto">
                        Khởi tạo kênh Web Widget đầu tiên để tiếp nhận và chăm sóc khách hàng trực tiếp trên website của bạn.
                    </p>
                    <button
                        type="button"
                        onClick={handleOpenCreateModal}
                        className="mt-2 px-4 py-2 bg-orange-500 hover:bg-orange-600 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer"
                    >
                        <Plus className="w-4 h-4" />
                        <span>Tạo Kênh Đầu Tiên</span>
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

            {/* Modal Form Cấu Hình Kênh */}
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
