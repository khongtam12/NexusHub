"use client";

import { useState, useEffect, useCallback } from "react";
import {
  channelService,
  ChannelConfig,
  ChannelResponse,
  ZaloBotConnectionResponse,
} from "@/services/channel.service";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { Plus, Bot, Loader2 } from "lucide-react";

import { ZaloBotChannelCard } from "./components/ZaloBotChannelCard";
import { ZaloBotModalForm } from "./components/ZaloBotModalForm";

function describeError(err: unknown, fallback: string): string {
  const axiosBody = (err as { response?: { data?: unknown } })?.response?.data;
  const reason = typeof axiosBody === "string" ? axiosBody : (err as { message?: string })?.message;
  return typeof reason === "string" && reason.trim() ? reason : fallback;
}

export function ZaloBotSettings() {
  const user = useAuthStore((state) => state.user);
  const tenantId = user?.lastActiveTenantId;

  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [connections, setConnections] = useState<Record<string, ZaloBotConnectionResponse>>({});
  const [checkingIds, setCheckingIds] = useState<string[]>([]);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [editingChannel, setEditingChannel] = useState<ChannelResponse | null>(null);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);

  const markChecking = (id: string, checking: boolean) => {
    setCheckingIds((prev) => (checking ? [...prev, id] : prev.filter((item) => item !== id)));
  };

  const loadConnection = useCallback(async (channelId: string) => {
    try {
      const status = await channelService.getZaloBotConnection(channelId);
      setConnections((prev) => ({ ...prev, [channelId]: status }));
    } catch (err) {
      console.error("Lỗi kiểm tra kết nối Zalo Bot:", err);
    } finally {
      markChecking(channelId, false);
    }
  }, []);

  const loadChannels = useCallback(async () => {
    if (!tenantId) return;
    try {
      const data = await channelService.getChannelsByType(tenantId, "ZALO_BOT");
      setChannels(data);
      setCheckingIds(data.map((channel) => channel.id));
      data.forEach((channel) => loadConnection(channel.id));
    } catch (err) {
      console.error("Lỗi lấy danh sách kênh Zalo Bot:", err);
      toast.error("Không tải được danh sách kênh Zalo Bot!");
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
      toast.success(isNowActive ? "Đã BẬT kênh Zalo Bot" : "Đã TẮT (tạm dừng) kênh Zalo Bot");
      markChecking(id, true);
      loadConnection(id);
    } catch (err) {
      console.error("Lỗi chuyển trạng thái kênh:", err);
      toast.error(describeError(err, "Không thể thay đổi trạng thái kênh!"));
    }
  };

  const handleReconnect = async (id: string) => {
    markChecking(id, true);
    try {
      const status = await channelService.reconnectZaloBot(id);
      setConnections((prev) => ({ ...prev, [id]: status }));
      if (status.connected && status.verificationOk !== false) {
        toast.success("Đã kết nối lại webhook thành công");
      } else {
        toast.warning("Đã đăng ký lại, nhưng Zalo chưa gọi được webhook");
      }
      if (tenantId) {
        setChannels(await channelService.getChannelsByType(tenantId, "ZALO_BOT"));
      }
    } catch (err) {
      console.error("Lỗi kết nối lại Zalo Bot:", err);
      toast.error(describeError(err, "Kết nối lại thất bại!"));
    } finally {
      markChecking(id, false);
    }
  };

  const handleSaveChannel = async (formData: { displayName: string; botToken: string; targetInboxId: string }) => {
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
      toast.success("Đã cập nhật kênh Zalo Bot");
      markChecking(editingChannel.id, true);
      loadConnection(editingChannel.id);
    } else {
      const created = await channelService.createChannel({
        tenantId,
        channelType: "ZALO_BOT",
        displayName: formData.displayName,
        targetInboxId: formData.targetInboxId,
        config: { botToken: formData.botToken, targetInboxId: formData.targetInboxId },
      });
      setChannels((prev) => [created, ...prev]);
      toast.success("Kết nối Zalo Bot thành công");
      markChecking(created.id, true);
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
      toast.success("Đã xóa kênh Zalo Bot");
    } catch (err) {
      console.error("Lỗi xóa kênh:", err);
      toast.error(describeError(err, "Xóa kênh thất bại, vui lòng thử lại!"));
    } finally {
      setDeleteTargetId(null);
    }
  };

  const openCreateModal = () => {
    setEditingChannel(null);
    setIsModalOpen(true);
  };

  const editingConfig = (editingChannel?.config ?? {}) as ChannelConfig;

  return (
    <div className="p-8 w-full space-y-6 text-white">
      <div className="flex items-center justify-between gap-4">
        <div>
          <h2 className="text-xl font-bold tracking-tight text-white">Quản Lý Kênh Zalo Bot</h2>
          <p className="text-xs text-slate-400 mt-1">
            Kết nối bot của Zalo Bot Platform. Tin khách nhắn cho bot trên Zalo vào thẳng Inbox, và câu trả lời của
            bạn được gửi lại qua đúng bot đó.
          </p>
          <p className="text-[11px] text-slate-500 mt-1">
            Gói miễn phí của Zalo Bot: mỗi bot nói chuyện với tối đa 50 người và gửi tối đa 3.000 tin mỗi tháng. Khách
            tìm bot qua mã QR hoặc link bạn chia sẻ.
          </p>
        </div>
        <button
          type="button"
          onClick={openCreateModal}
          className="px-4 py-2 bg-blue-600 hover:bg-blue-700 font-semibold text-xs rounded-xl transition flex items-center gap-2 shadow-lg shadow-blue-600/20 active:scale-95 cursor-pointer shrink-0"
        >
          <Plus className="w-4 h-4" />
          <span>Kết Nối Bot Mới</span>
        </button>
      </div>

      {isLoading ? (
        <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
          <Loader2 className="w-6 h-6 animate-spin text-blue-500" />
          <span>Đang tải danh sách kênh Zalo Bot...</span>
        </div>
      ) : channels.length === 0 ? (
        <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
          <div className="mx-auto w-12 h-12 rounded-2xl bg-blue-500/10 border border-blue-500/20 flex items-center justify-center text-blue-400">
            <Bot className="w-6 h-6" />
          </div>
          <p className="text-sm text-slate-200 font-medium">Chưa có bot Zalo nào được kết nối</p>
          <p className="text-xs text-slate-500 max-w-sm mx-auto leading-relaxed">
            Trên app Zalo, tìm <span className="text-slate-400">Zalo Bot Manager</span> và chọn{" "}
            <span className="text-slate-400">Tạo bot</span> để lấy token, rồi dán vào đây.
          </p>
          <button
            type="button"
            onClick={openCreateModal}
            className="mt-2 px-4 py-2 bg-blue-600 hover:bg-blue-700 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            <span>Kết Nối Bot Đầu Tiên</span>
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
          {channels.map((channel) => (
            <ZaloBotChannelCard
              key={channel.id}
              channel={channel}
              connection={connections[channel.id]}
              isCheckingConnection={checkingIds.includes(channel.id)}
              onToggleStatus={handleToggleStatus}
              onEdit={(target) => {
                setEditingChannel(target);
                setIsModalOpen(true);
              }}
              onReconnect={handleReconnect}
              onDelete={setDeleteTargetId}
            />
          ))}
        </div>
      )}

      <ZaloBotModalForm
        key={editingChannel ? editingChannel.id : "create"}
        isOpen={isModalOpen}
        editingChannelId={editingChannel ? editingChannel.id : null}
        initialDisplayName={editingChannel?.displayName || ""}
        initialTargetInboxId={editingConfig.targetInboxId || ""}
        maskedBotToken={editingConfig.botToken}
        botName={editingConfig.botName}
        onClose={() => {
          setIsModalOpen(false);
          setEditingChannel(null);
        }}
        onSaveSuccess={handleSaveChannel}
      />

      <ConfirmModal
        isOpen={!!deleteTargetId}
        title="Xác Nhận Xóa Kênh Zalo Bot?"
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
