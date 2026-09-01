"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, Popconfirm, Skeleton } from "antd";
import { GithubOutlined, PlusOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { formatServerTime } from "@/lib/datetime";
import { githubConnectionService, type GithubConnectionResponse } from "@/services/github-connection.service";
import { GithubRepoPickerModal } from "./github-repo-picker-modal";

interface GithubConnectionPanelProps {
  canManage: boolean;
  onSourceCreated: () => void;
}

// Giai đoạn B5 P4 (knowledge-b5-github-oauth-connector-plan-v0.1.md §4.2) --
// khối trạng thái "Connect GitHub account" (đọc được repo riêng tư), khác
// hẳn connector "public repo" của B4 (dán tay owner/repo, không cần khối
// này). Đặt trong ManageSourcesPage khi lọc theo GITHUB.
export function GithubConnectionPanel({ canManage, onSourceCreated }: GithubConnectionPanelProps) {
  const [connection, setConnection] = useState<GithubConnectionResponse | null>(null);
  const [isConnecting, setIsConnecting] = useState(false);
  const [isDisconnecting, setIsDisconnecting] = useState(false);
  const [showRepoPicker, setShowRepoPicker] = useState(false);

  const loadConnection = useCallback(async () => {
    try {
      const result = await githubConnectionService.getConnection();
      setConnection(result);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to load GitHub connection status");
    }
  }, []);

  useEffect(() => {
    loadConnection();
  }, [loadConnection]);

  const handleConnect = async () => {
    setIsConnecting(true);
    try {
      const { installUrl } = await githubConnectionService.getConnectUrl();
      // Điều hướng cả trang (không phải popup) -- Setup URL của GitHub App
      // đã khai báo cố định trỏ về app/dashboard/knowledge/github/callback,
      // đúng khuôn đã đăng ký ở GitHub (P0).
      window.location.href = installUrl;
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to start GitHub connection");
      setIsConnecting(false);
    }
  };

  const handleDisconnect = async () => {
    setIsDisconnecting(true);
    try {
      await githubConnectionService.disconnect();
      toast.success("GitHub disconnected");
      await loadConnection();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to disconnect");
    } finally {
      setIsDisconnecting(false);
    }
  };

  if (connection === null) {
    return <Skeleton.Button active className="mb-4" style={{ width: 320, height: 40 }} />;
  }

  return (
    <>
      <div className="mb-4 flex items-center justify-between rounded-xl border border-white/8 bg-white/[0.02] px-4 py-3">
        <div className="flex items-center gap-2 text-sm">
          <GithubOutlined className="text-slate-300" />
          {connection.connected ? (
            <span className="text-slate-200">
              Connected as <span className="font-medium text-white">{connection.githubAccountLogin}</span>
              {connection.connectedAt && (
                <span className="text-slate-500"> · since {formatServerTime(connection.connectedAt)}</span>
              )}
            </span>
          ) : (
            <span className="text-slate-400">
              GitHub account not connected — connect to sync private repos. Public repos can still be added
              manually via New source → GitHub (public repo).
            </span>
          )}
        </div>

        {canManage && (
          <div className="flex items-center gap-2">
            {connection.connected ? (
              <>
                <Button size="small" icon={<PlusOutlined />} onClick={() => setShowRepoPicker(true)}>
                  Add source from repo
                </Button>
                <Popconfirm
                  title="Disconnect GitHub?"
                  description="Existing sources keep their synced content but stop syncing until reconnected."
                  onConfirm={handleDisconnect}
                  okText="Disconnect"
                  cancelText="Cancel"
                >
                  <Button size="small" danger loading={isDisconnecting}>
                    Disconnect
                  </Button>
                </Popconfirm>
              </>
            ) : (
              <Button size="small" type="primary" icon={<GithubOutlined />} loading={isConnecting} onClick={handleConnect}>
                Connect GitHub account
              </Button>
            )}
          </div>
        )}
      </div>

      {showRepoPicker && connection.connectionId && (
        <GithubRepoPickerModal
          connectionId={connection.connectionId}
          onClose={() => setShowRepoPicker(false)}
          onCreated={() => {
            setShowRepoPicker(false);
            onSourceCreated();
          }}
        />
      )}
    </>
  );
}
