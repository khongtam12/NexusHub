"use client";

import { useEffect, useCallback, useState } from "react";
import { useSearchParams, useRouter } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";
import { ApiError } from "@/services/api";
import { channelService, ChannelResponse } from "@/services/channel.service";
import { toast } from "@/components/ui/toast";
import { EmailHeroCard } from "./EmailHeroCard";
import { StartEmailSetupCard } from "./StartEmailSetupCard";
import { AddEmailModal } from "./AddEmailModal";
import { ConfirmModal } from "@/components/ui/confirm-modal";

export function EmailDomainsTab() {
  const user = useAuthStore((s) => s.user);
  const tenantId = user?.lastActiveTenantId ?? "";

  const searchParams = useSearchParams();
  const router = useRouter();

  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);
  const [oauthResult, setOauthResult] = useState<"success" | "error" | null>(null);
  const [oauthProvider, setOauthProvider] = useState<"GMAIL" | "MICROSOFT_GRAPH" | null>(null);
  const [oauthErrorMessage, setOauthErrorMessage] = useState<string | null>(null);
  const loadEmailChannels = useCallback(async () => {
    if (!tenantId) {
      setIsLoading(false);
      return;
    }

    setIsLoading(true);
    try {
      const all = await channelService.getActiveEmailChannelsByTenant(tenantId);
      setChannels(all);
    } catch {
      toast.error("Không thể tải danh sách email channel");
    } finally {
      setIsLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    loadEmailChannels();
  }, [loadEmailChannels]);

  useEffect(() => {
    const oauth = searchParams.get("oauth");
    const provider = searchParams.get("provider");
    const message = searchParams.get("message");

    if (oauth === "success" || oauth === "error") {
      setOauthResult(oauth as "success" | "error");
      setOauthProvider(
        provider === "MICROSOFT_GRAPH"
          ? "MICROSOFT_GRAPH"
          : "GMAIL"
      );
      setOauthErrorMessage(message);

      setIsModalOpen(true);

      const next = new URLSearchParams(searchParams.toString());
      next.delete("oauth");
      next.delete("provider");
      next.delete("message");

      router.replace(
        `/dashboard/settings?tab=email&${next.toString()}`,
        { scroll: false }
      );
    }
  }, [searchParams, router]);

  const handleToggleStatus = async (ch: ChannelResponse) => {
    try {
      const updated = await channelService.toggleChannelStatus(ch.id);
      setChannels((prev) => prev.map((c) => (c.id === ch.id ? updated : c)));
      toast.success(`Email ${updated.isActive ? "kích hoạt" : "tạm dừng"}`);
    } catch (error) {
      toast.error(
        error instanceof ApiError
          ? error.message
          : "Không thể thay đổi trạng thái email channel"
      );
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
      <EmailHeroCard onConnectClick={() => setIsModalOpen(true)} />

      <StartEmailSetupCard
        channels={channels}
        isLoading={isLoading}
        onOpenModal={() => setIsModalOpen(true)}
        onToggleStatus={handleToggleStatus}
        onDeleteChannel={(id) => setDeleteTargetId(id)}
      />

      {isModalOpen && (
        <AddEmailModal
          tenantId={tenantId}
          onClose={() => setIsModalOpen(false)}
          onSuccess={loadEmailChannels}
          oauthResult={oauthResult}
          oauthProvider={oauthProvider}
          oauthErrorMessage={oauthErrorMessage}
          onConnected={() => setOauthResult("success")}
        />
      )}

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
