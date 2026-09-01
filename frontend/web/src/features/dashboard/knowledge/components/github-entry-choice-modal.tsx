"use client";

import { useState } from "react";
import { Modal } from "antd";
import { GithubOutlined, GlobalOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { githubConnectionService } from "@/services/github-connection.service";

interface GithubEntryChoiceModalProps {
  onClose: () => void;
  /** Người dùng chọn "dùng public repo" -- caller tự mở form thủ công (CreateSourceModal locked GITHUB). */
  onChoosePublicRepo: () => void;
}

// Giai đoạn B6.1 (sửa sau phản hồi người dùng 2026-08-31) -- chỉ hiện khi
// CHƯA connect GitHub (useGithubSourceEntry đã tra trước). Đã connect thì
// đi thẳng repo picker, không qua modal này -- đúng ý "đã connect thì mở
// form/picker ngay lập tức là ổn, chỉ thiếu bước chọn lúc CHƯA connect".
export function GithubEntryChoiceModal({ onClose, onChoosePublicRepo }: GithubEntryChoiceModalProps) {
  const [isConnecting, setIsConnecting] = useState(false);

  const handleConnect = async () => {
    setIsConnecting(true);
    try {
      const { installUrl } = await githubConnectionService.getConnectUrl();
      window.location.href = installUrl;
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to start GitHub connection");
      setIsConnecting(false);
    }
  };

  return (
    <Modal title="Add from GitHub" open onCancel={onClose} footer={null} width={480}>
      <div className="grid grid-cols-1 gap-3">
        <button
          type="button"
          disabled={isConnecting}
          onClick={handleConnect}
          className={`flex flex-col items-start gap-1 rounded-xl border border-white/8 bg-white/[0.02] p-4 text-left transition ${
            isConnecting ? "cursor-not-allowed opacity-50" : "cursor-pointer hover:bg-white/5"
          }`}
        >
          <span className="flex items-center gap-2 text-sm font-medium text-white">
            <GithubOutlined /> Connect GitHub account
          </span>
          <span className="text-xs text-slate-500">Sign in — browse and pick repos, includes private ones</span>
        </button>

        <button
          type="button"
          onClick={() => {
            onClose();
            onChoosePublicRepo();
          }}
          className="flex cursor-pointer flex-col items-start gap-1 rounded-xl border border-white/8 bg-white/[0.02] p-4 text-left transition hover:bg-white/5"
        >
          <span className="flex items-center gap-2 text-sm font-medium text-white">
            <GlobalOutlined /> Use a public repo
          </span>
          <span className="text-xs text-slate-500">No login — paste a public repo&apos;s owner/name</span>
        </button>
      </div>
    </Modal>
  );
}
