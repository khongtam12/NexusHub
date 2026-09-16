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
            console.error("Lỗi kiểm tra kết nối Telegram:", err);
        } finally {
            markChecking(channelId, false);
        }
    }, []);

    // Không setState trước lần await đầu tiên: isLoading đã mặc định true, nên
    // effect không đụng state một cách đồng bộ.
    const loadChannels = useCallback(async () => {
        if (!tenantId) return;
        try {
            const data = await channelService.getChannelsByType(tenantId, "TELEGRAM");
            setChannels(data);
            data.forEach((channel) => loadConnection(channel.id));
        } catch (err) {
            console.error("Lỗi lấy danh sách kênh Telegram:", err);
            toast.error("Không tải được danh sách kênh Telegram!");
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
            // Lombok sinh getter isActive() nên JSON có thể về dưới khoá "active".
            const isNowActive = updated.isActive ?? (updated as { active?: boolean }).active;
            toast.success(isNowActive ? "Đã BẬT kênh Telegram" : "Đã TẮT (tạm dừng) kênh Telegram");
            // Bật/tắt kênh cũng gắn/gỡ webhook nên trạng thái đổi theo.
            loadConnection(id);
        } catch (err: any) {
            console.error("Lỗi chuyển trạng thái kênh:", err);
            toast.error(describeError(err, "Không thể thay đổi trạng thái kênh!"));
        }
    };

    const handleReconnect = async (id: string) => {
        markChecking(id, true);
        try {
            const status = await channelService.reconnectTelegram(id);
            setConnections((prev) => ({ ...prev, [id]: status }));
            toast.success(status.connected ? "Đã kết nối lại webhook thành công" : "Đã gửi yêu cầu, webhook vẫn chưa sẵn sàng");
            // Đăng ký lại có thể cập nhật botUsername trong config.
            if (tenantId) {
                const data = await channelService.getChannelsByType(tenantId, "TELEGRAM");
                setChannels(data);
            }
        } catch (err: any) {
            console.error("Lỗi kết nối lại Telegram:", err);
            toast.error(describeError(err, "Kết nối lại thất bại!"));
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
            // Để trống nghĩa là giữ token cũ - không gửi khoá này lên thì backend giữ nguyên.
            if (formData.botToken) config.botToken = formData.botToken;
            if (formData.targetInboxId) config.targetInboxId = formData.targetInboxId;

            const updated = await channelService.updateChannel(editingChannel.id, {
                displayName: formData.displayName,
                targetInboxId: formData.targetInboxId,
                config,
            });
            setChannels((prev) => prev.map((c) => (c.id === editingChannel.id ? updated : c)));
            toast.success("Đã cập nhật kênh Telegram");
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
            toast.success("Kết nối bot Telegram thành công");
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
            toast.success("Đã xóa kênh Telegram");
        } catch (err: any) {
            console.error("Lỗi xóa kênh:", err);
            toast.error(describeError(err, "Xóa kênh thất bại, vui lòng thử lại!"));
        } finally {
            setDeleteTargetId(null);
        }
    };

    // ChannelResponse.config là union với Record<string, unknown> nên truy cập thẳng
    // sẽ ra kiểu unknown; thu hẹp một lần ở đây thay vì ép kiểu rải rác trong JSX.
    const editingConfig = (editingChannel?.config ?? {}) as ChannelConfig;

    return (
        <div className="p-8 w-full space-y-6 text-white">
            <div className="flex items-center justify-between">
                <div>
                    <h2 className="text-xl font-bold tracking-tight text-white">Quản Lý Kênh Telegram</h2>
                    <p className="text-xs text-slate-400 mt-1">
                        Kết nối nhiều bot Telegram cùng lúc. Tin nhắn khách gửi tới bot sẽ vào thẳng Inbox, và câu trả
                        lời của bạn được gửi ngược lại đúng bot đó.
                    </p>
                </div>
                <button
                    type="button"
                    onClick={handleOpenCreateModal}
                    className="px-4 py-2 bg-sky-500 hover:bg-sky-600 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-sky-500/20 active:scale-95 cursor-pointer"
                >
                    <Plus className="w-4 h-4" />
                    <span>Kết Nối Bot Mới</span>
                </button>
            </div>

            {isLoading ? (
                <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
                    <Loader2 className="w-6 h-6 animate-spin text-sky-500" />
                    <span>Đang tải danh sách kênh Telegram...</span>
                </div>
            ) : channels.length === 0 ? (
                <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
                    <div className="mx-auto w-12 h-12 rounded-2xl bg-sky-500/10 border border-sky-500/20 flex items-center justify-center text-sky-400">
                        <Send className="w-6 h-6" />
                    </div>
                    <p className="text-sm text-slate-200 font-medium">Chưa có bot Telegram nào được kết nối</p>
                    <p className="text-xs text-slate-500 max-w-sm mx-auto leading-relaxed">
                        Nhắn <span className="font-mono text-slate-400">/newbot</span> cho{" "}
                        <span className="font-mono text-slate-400">@BotFather</span> trên Telegram để tạo bot, rồi dán
                        token vào đây.
                    </p>
                    <button
                        type="button"
                        onClick={handleOpenCreateModal}
                        className="mt-2 px-4 py-2 bg-sky-500 hover:bg-sky-600 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer"
                    >
                        <Plus className="w-4 h-4" />
                        <span>Kết Nối Bot Đầu Tiên</span>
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
                title="Xác Nhận Xóa Kênh Telegram?"
                description="Hệ thống sẽ gỡ webhook khỏi bot và xóa kênh. Bot sẽ ngừng nhận tin nhắn vào Inbox. Bạn có chắc chắn muốn tiếp tục?"
                confirmText="Xóa Kênh"
                cancelText="Hủy Bỏ"
                variant="danger"
                onClose={() => setDeleteTargetId(null)}
                onConfirm={handleConfirmDelete}
            />
        </div>
    );
}
