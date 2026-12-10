"use client";

import { useEffect, useState } from "react";
import { consumeSessionEndedNotice, getSessionNotice } from "@/lib/session-notice";

export function useLoginSessionError(reason: string | null, loginPath: string) {
  const [error, setError] = useState(() =>
    reason === "account-suspended" ? getSessionNotice(reason)?.message ?? "" : "",
  );

  useEffect(() => {
    if (reason !== "session-ended" || !consumeSessionEndedNotice(loginPath)) return;
    // This external, per-tab notice is only readable after hydration and is consumed once.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setError(getSessionNotice(reason)?.message ?? "");
  }, [reason, loginPath]);

  return [error, setError] as const;
}
