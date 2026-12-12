"use client";

import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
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

const SubscriptionEntitlementsContext =
  createContext<SubscriptionEntitlementsContextValue | null>(null);

export function SubscriptionEntitlementsProvider({
  children,
}: {
  children: ReactNode;
}) {
  const tenantId = useActiveWorkspace();
  const [loadedTenantId, setLoadedTenantId] = useState<string | null>(null);
  const [overview, setOverview] = useState<SubscriptionOverview | null>(null);
  const [entitlements, setEntitlements] =
    useState<SubscriptionEntitlements | null>(null);
  const [plans, setPlans] = useState<SubscriptionPlan[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const requestSeqRef = useRef(0);
  const activeTenantRef = useRef<string | null>(tenantId);

  useEffect(() => {
    activeTenantRef.current = tenantId;
  }, [tenantId]);

  const refresh = useCallback(async () => {
    const requestId = ++requestSeqRef.current;
    const targetTenantId = tenantId;

    if (!targetTenantId) {
      setLoadedTenantId(null);
      setOverview(null);
      setEntitlements(null);
      setPlans([]);
      setError(null);
      setLoading(false);
      return;
    }

    setLoading(true);
    setError(null);
    try {
      const [overviewResult, entitlementsResult, plansResult] =
        await Promise.allSettled([
          subscriptionService.getOverview(targetTenantId),
          subscriptionService.getEntitlements(targetTenantId),
          subscriptionService.listPlans(),
        ]);

      // Discard stale responses from an earlier workspace or superseded refresh.
      if (
        requestSeqRef.current !== requestId ||
        activeTenantRef.current !== targetTenantId
      ) {
        return;
      }

      setLoadedTenantId(targetTenantId);
      setOverview(
        overviewResult.status === "fulfilled" ? overviewResult.value : null,
      );
      setEntitlements(
        entitlementsResult.status === "fulfilled"
          ? entitlementsResult.value
          : null,
      );
      if (plansResult.status === "fulfilled") {
        setPlans(
          [...plansResult.value].sort(
            (left, right) => left.tierRank - right.tierRank,
          ),
        );
      }

      // Only surface an entitlement verification error if entitlements itself failed;
      // a listPlans() failure must never hide EXPIRED/SUSPENDED status banners.
      if (entitlementsResult.status === "rejected") {
        console.error(
          "Could not load subscription entitlements",
          entitlementsResult.reason,
        );
        setError("Plan access could not be checked. Try refreshing this page.");
      } else if (overviewResult.status === "rejected") {
        console.warn(
          "Could not load subscription overview",
          overviewResult.reason,
        );
      } else if (plansResult.status === "rejected") {
        console.warn("Could not load subscription plans", plansResult.reason);
      }
    } finally {
      if (
        requestSeqRef.current === requestId &&
        activeTenantRef.current === targetTenantId
      ) {
        setLoading(false);
      }
    }
  }, [tenantId]);

  useEffect(() => {
    const timer = window.setTimeout(() => void refresh(), 0);
    return () => window.clearTimeout(timer);
  }, [refresh]);

  const value = useMemo<SubscriptionEntitlementsContextValue>(() => {
    const isCurrentTenantData = Boolean(tenantId && loadedTenantId === tenantId);
    const scopedOverview = isCurrentTenantData ? overview : null;
    const scopedEntitlements = isCurrentTenantData ? entitlements : null;
    const accessMode: SubscriptionAccessMode =
      scopedEntitlements?.accessMode ?? "FULL";
    return {
      overview: scopedOverview,
      entitlements: scopedEntitlements,
      accessMode,
      isExpiredRecovery: accessMode === "EXPIRED_RECOVERY",
      isSuspendedLocked: accessMode === "SUSPENDED_LOCKED",
      plans,
      loading: loading || (Boolean(tenantId) && !isCurrentTenantData),
      error: isCurrentTenantData ? error : null,
      hasFeature: (featureKey) => Boolean(scopedEntitlements?.features?.[featureKey]),
      quotaLimit: (quotaKey) => {
        const quota = scopedEntitlements?.quotas?.[quotaKey];
        if (!quota || quota.unlimited) return null;
        return quota.limit;
      },
      canAddWithinQuota: (quotaKey, currentUsage) => {
        const quota = scopedEntitlements?.quotas?.[quotaKey];
        if (!quota) return false;
        return (
          quota.unlimited || quota.limit == null || currentUsage < quota.limit
        );
      },
      refresh,
    };
  }, [entitlements, error, loadedTenantId, loading, overview, plans, refresh, tenantId]);

  return (
    <SubscriptionEntitlementsContext.Provider value={value}>
      {children}
    </SubscriptionEntitlementsContext.Provider>
  );
}

export function useSubscriptionEntitlements(): SubscriptionEntitlementsContextValue {
  const context = useContext(SubscriptionEntitlementsContext);
  if (!context) {
    throw new Error(
      "useSubscriptionEntitlements must be used inside SubscriptionEntitlementsProvider",
    );
  }
  return context;
}
