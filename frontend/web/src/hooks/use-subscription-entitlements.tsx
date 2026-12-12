"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import {
  subscriptionService,
  type SubscriptionAccessMode,
  type SubscriptionEntitlements,
  type SubscriptionOverview,
  type SubscriptionPlan,
} from "@/services/subscription.service";

interface SubscriptionEntitlementsContextValue {
  overview: SubscriptionOverview | null;
  entitlements: SubscriptionEntitlements | null;
  accessMode: SubscriptionAccessMode;
  isExpiredRecovery: boolean;
  isSuspendedLocked: boolean;
  plans: SubscriptionPlan[];
  loading: boolean;
  error: string | null;
  hasFeature: (featureKey: string) => boolean;
  quotaLimit: (quotaKey: string) => number | null;
  canAddWithinQuota: (quotaKey: string, currentUsage: number) => boolean;
  refresh: () => Promise<void>;
}

const SubscriptionEntitlementsContext = createContext<SubscriptionEntitlementsContextValue | null>(null);

export function SubscriptionEntitlementsProvider({ children }: { children: ReactNode }) {
  const tenantId = useActiveWorkspace();
  const [overview, setOverview] = useState<SubscriptionOverview | null>(null);
  const [entitlements, setEntitlements] = useState<SubscriptionEntitlements | null>(null);
  const [plans, setPlans] = useState<SubscriptionPlan[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const refresh = useCallback(async () => {
    if (!tenantId) {
      setOverview(null);
      setEntitlements(null);
      setPlans([]);
      setLoading(false);
      return;
    }
    setLoading(true);
    setError(null);
    try {
      const [nextOverview, nextEntitlements, nextPlans] = await Promise.all([
        subscriptionService.getOverview(tenantId),
        subscriptionService.getEntitlements(tenantId),
        subscriptionService.listPlans(),
      ]);
      setOverview(nextOverview);
      setEntitlements(nextEntitlements);
      setPlans([...nextPlans].sort((left, right) => left.tierRank - right.tierRank));
    } catch (loadError) {
      console.error("Could not load subscription entitlements", loadError);
      setError("Plan access could not be checked. Try refreshing this page.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    const timer = window.setTimeout(() => void refresh(), 0);
    return () => window.clearTimeout(timer);
  }, [refresh]);

  const value = useMemo<SubscriptionEntitlementsContextValue>(() => {
    const accessMode: SubscriptionAccessMode = entitlements?.accessMode ?? "FULL";
    return {
      overview,
      entitlements,
      accessMode,
      isExpiredRecovery: accessMode === "EXPIRED_RECOVERY",
      isSuspendedLocked: accessMode === "SUSPENDED_LOCKED",
      plans,
      loading,
      error,
      hasFeature: (featureKey) => Boolean(entitlements?.features?.[featureKey]),
      quotaLimit: (quotaKey) => {
        const quota = entitlements?.quotas?.[quotaKey];
        if (!quota || quota.unlimited) return null;
        return quota.limit;
      },
      canAddWithinQuota: (quotaKey, currentUsage) => {
        const quota = entitlements?.quotas?.[quotaKey];
        if (!quota) return false;
        return quota.unlimited || quota.limit == null || currentUsage < quota.limit;
      },
      refresh,
    };
  }, [entitlements, error, loading, overview, plans, refresh]);

  return (
    <SubscriptionEntitlementsContext.Provider value={value}>
      {children}
    </SubscriptionEntitlementsContext.Provider>
  );
}

export function useSubscriptionEntitlements(): SubscriptionEntitlementsContextValue {
  const context = useContext(SubscriptionEntitlementsContext);
  if (!context) {
    throw new Error("useSubscriptionEntitlements must be used inside SubscriptionEntitlementsProvider");
  }
  return context;
}
