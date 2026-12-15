"use client";

import { useCallback, useEffect, useState } from "react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import {
  knowledgeStatsService,
  type KnowledgeQuotaStatusResponse,
} from "@/services/knowledge-stats.service";

type Snapshot = {
  status: KnowledgeQuotaStatusResponse | null;
  refreshing: boolean;
};

let sharedSnapshot: Snapshot = { status: null, refreshing: false };
const listeners = new Set<() => void>();

function setSharedSnapshot(next: Snapshot) {
  sharedSnapshot = next;
  listeners.forEach((listener) => listener());
}

export function useKnowledgeQuotaStatus() {
  const { accessMode, loading: entitlementsLoading } =
    useSubscriptionEntitlements();
  const [snapshot, setSnapshot] = useState<Snapshot>(sharedSnapshot);

  useEffect(() => {
    const sync = () => setSnapshot(sharedSnapshot);
    listeners.add(sync);
    sync();
    return () => {
      listeners.delete(sync);
    };
  }, []);

  const refresh = useCallback(async () => {
    if (entitlementsLoading || accessMode !== "FULL") {
      setSharedSnapshot({ status: null, refreshing: false });
      return;
    }
    setSharedSnapshot({ ...sharedSnapshot, refreshing: true });
    try {
      const next = await knowledgeStatsService.quotaStatus();
      setSharedSnapshot({ status: next, refreshing: false });
    } catch {
      setSharedSnapshot({ ...sharedSnapshot, refreshing: false });
    }
  }, [accessMode, entitlementsLoading]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const isOverQuota = Boolean(
    snapshot.status?.overQuota &&
      !snapshot.status.unlimited &&
      snapshot.status.limitBytes != null,
  );

  return {
    status: snapshot.status,
    isOverQuota,
    refreshing: snapshot.refreshing,
    refresh,
  };
}
