"use client";

import { useEffect, useCallback, useState } from "react";
import { useSearchParams, useRouter } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";
import { ApiError } from "@/services/api";
import { channelService, EmailChannelResponse } from "@/services/channel.service";
import { toast } from "@/components/ui/toast";
import { StartEmailSetupCard } from "./StartEmailSetupCard";
import { AddEmailModal } from "./AddEmailModal";
import { ConfirmModal } from "@/components/ui/confirm-modal";

interface EmailDomainsTabProps {
  connectRequestId?: number;
}

export function EmailDomainsTab({ connectRequestId = 0 }: EmailDomainsTabProps) {
  const user = useAuthStore((s) => s.user);
  const tenantId = user?.lastActiveTenantId ?? "";

  const searchParams = useSearchParams();
  const router = useRouter();

  const [channels, setChannels] = useState<EmailChannelResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [deleteTargetId, setDeleteTargetId] = useState<string | null>(null);
  const [oauthResult, setOauthResult] = useState<"success" | "error" | null>(null);
  const [oauthProvider, setOauthProvider] = useState<"GMAIL" | "MICROSOFT_GRAPH" | null>(null);
  const [oauthErrorMessage, setOauthErrorMessage] = useState<string | null>(null);

  const openFreshModal = () => {
    setOauthResult(null);
    setOauthProvider(null);
    setOauthErrorMessage(null);
    setIsModalOpen(true);
  };

  const closeModal = () => {
    setIsModalOpen(false);
    setOauthResult(null);
    setOauthProvider(null);
    setOauthErrorMessage(null);
  };

  const loadEmailChannels = useCallback(async () => {
    if (!tenantId) {
      setIsLoading(false);
      return;
    }

    setIsLoading(true);
    try {
      const all = await channelService.getEmailChannelsByTenant(tenantId);
      setChannels(all);
    } catch {
      toast.error("Failed to load email channels");
    } finally {
      setIsLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    if (connectRequestId > 0) {
      openFreshModal();
    }
  }, [connectRequestId]);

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

  const handleToggleStatus = async (ch: EmailChannelResponse) => {
    try {
      const updated = await channelService.toggleChannelStatus(ch.id);
      setChannels((prev) => prev.map((c) => (c.id === ch.id ? { ...c, isActive: updated.isActive } : c)));
      toast.success(`Email ${updated.isActive ? "activated" : "paused"}`);
    } catch (error) {
      toast.error(
        error instanceof ApiError
          ? error.message
          : "Failed to update email channel status"
      );
    }
  };

  const handleDelete = async () => {
    if (!deleteTargetId) return;
    try {
      await channelService.deleteChannel(deleteTargetId);
      setChannels((prev) => prev.filter((c) => c.id !== deleteTargetId));
      toast.success("Email channel deleted");
    } catch {
      toast.error("Delete failed");
    } finally {
      setDeleteTargetId(null);
    }
  };

  return (
    <div className="space-y-4">
      <StartEmailSetupCard
        channels={channels}
        isLoading={isLoading}
        onOpenModal={openFreshModal}
        onToggleStatus={handleToggleStatus}
        onDeleteChannel={(id) => setDeleteTargetId(id)}
      />

      {isModalOpen && (
        <AddEmailModal
          tenantId={tenantId}
          onClose={closeModal}
          onSuccess={loadEmailChannels}
          oauthResult={oauthResult}
          oauthProvider={oauthProvider}
          oauthErrorMessage={oauthErrorMessage}
        />
      )}

      <ConfirmModal
        isOpen={!!deleteTargetId}
        title="Delete Email Channel"
        description="Are you sure you want to delete this email channel? This action cannot be undone."
        confirmText="Delete"
        variant="danger"
        onConfirm={handleDelete}
        onClose={() => setDeleteTargetId(null)}
      />
    </div>
  );
}
