"use client";

import { useState } from "react";
import { githubConnectionService } from "@/services/github-connection.service";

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
