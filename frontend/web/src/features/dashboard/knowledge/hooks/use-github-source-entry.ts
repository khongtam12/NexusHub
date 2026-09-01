"use client";

import { useState } from "react";
import { githubConnectionService } from "@/services/github-connection.service";

// Giai đoạn B6.1 (sửa sau phản hồi người dùng 2026-08-31) -- điểm gate dùng
// chung cho mọi nơi có ý định "tạo GitHub source":
//
// - Đã connect -> mở thẳng repo picker (chọn từ danh sách, không gõ tay).
// - CHƯA connect -> KHÔNG tự rơi thẳng vào form public-repo nữa (bản đầu
//   làm vậy, người dùng phản hồi: mất quyền chọn, tưởng luôn phải gõ tay dù
//   chưa kịp connect) -- mở 1 modal nhỏ (GithubEntryChoiceModal) cho chọn
//   tường minh giữa "Connect account" và "Dùng public repo (form)".
// - Tra lỗi (mạng, 5xx...) -- cùng xử lý như "chưa connect": mở modal chọn,
//   không được kẹt người dùng lại mà cũng không được ÂM THẦM chọn hộ 1 nhánh.
export function useGithubSourceEntry() {
  const [repoPickerConnectionId, setRepoPickerConnectionId] = useState<string | null>(null);
  const [showEntryChoice, setShowEntryChoice] = useState(false);
  const [isChecking, setIsChecking] = useState(false);

  const openGithubEntry = async (): Promise<void> => {
    setIsChecking(true);
    try {
      const connection = await githubConnectionService.getConnection();
      if (connection.connected && connection.connectionId) {
        setRepoPickerConnectionId(connection.connectionId);
      } else {
        setShowEntryChoice(true);
      }
    } catch {
      setShowEntryChoice(true);
    } finally {
      setIsChecking(false);
    }
  };

  return {
    repoPickerConnectionId,
    closeRepoPicker: () => setRepoPickerConnectionId(null),
    showEntryChoice,
    closeEntryChoice: () => setShowEntryChoice(false),
    openGithubEntry,
    isCheckingGithubConnection: isChecking,
  };
}
