"use client";

import { useState, useEffect, useCallback } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { channelService, ChannelResponse } from "@/services/channel.service";
import { toast } from "@/components/ui/toast";
import { EmailHeroCard } from "./EmailHeroCard";
import { StartEmailSetupCard } from "./StartEmailSetupCard";
import { AddEmailModal } from "./AddEmailModal";
import { ConfirmModal } from "@/components/ui/confirm-modal";

export function EmailDomainsTab() {
  const user = useAuthStore((s) => s.user);
  const tenantId = user?.lastActiveTenantId ?? "";

  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);

  const loadEmailChannels = useCallback(async () => {
    if (!tenantId) {
      setIsLoading(false);
      return;
    }
    setIsLoading(true);
    try {
      const all = await channelService.getChannelsByTenant(tenantId);
      setChannels(all.filter((c) => c.channelType === "EMAIL"));
    } catch {
      toast.error("Không thể tải danh sách email channel");
    } finally {
      setIsLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    loadEmailChannels();
  }, [loadEmailChannels]);

  const handleToggleStatus = async (ch: ChannelResponse) => {
    try {
      const updated = await channelService.toggleChannelStatus(ch.id);
      setChannels((prev) => prev.map((c) => (c.id === ch.id ? updated : c)));
      toast.success(`Email ${updated.isActive ? "kích hoạt" : "tạm dừng"}`);
    } catch {
      toast.error("Không thể thay đổi trạng thái email channel");
    }
  };

  const handleDelete = async () => {
    if (!deleteTargetId) return;
    try {
      await channelService.deleteChannel(deleteTargetId);
      setChannels((prev) => prev.filter((c) => c.id !== deleteTargetId));
      toast.success("Đã xóa email channel");
    } catch {
      toast.error("Xóa thất bại");
    } finally {
      setDeleteTargetId(null);
    }
  };

  return (
    <div className="py-2 space-y-2">
      {/* Hero Card section */}
      <EmailHeroCard onConnectClick={() => setIsModalOpen(true)} />

      {/* Start Email Setup Card */}
      <StartEmailSetupCard
        channels={channels}
        isLoading={isLoading}
        onOpenModal={() => setIsModalOpen(true)}
        onToggleStatus={handleToggleStatus}
        onDeleteChannel={(id) => setDeleteTargetId(id)}
      />

      {/* Add Email Modal */}
      {isModalOpen && (
        <AddEmailModal
          tenantId={tenantId}
          onClose={() => setIsModalOpen(false)}
          onSuccess={loadEmailChannels}
        />
      )}

      {/* Confirm Delete Modal */}
      <ConfirmModal
        isOpen={!!deleteTargetId}
        title="Xóa Email Channel"
        description="Bạn có chắc chắn muốn xóa email channel này? Hành động này không thể hoàn tác."
        confirmText="Xóa"
        variant="danger"
        onConfirm={handleDelete}
        onClose={() => setDeleteTargetId(null)}
      />
    </div>
  );
}
