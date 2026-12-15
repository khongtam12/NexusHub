"use client";

import { useEffect, useMemo, useState } from "react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PERMISSIONS } from "@/constants/permission-keys";
import { PLAN_FEATURES } from "@/constants/plan-features";
import { useReportAccess } from "@/features/dashboard/reports/use-report-access";
import { shiftDate, todayInZone } from "@/features/dashboard/reports/report-format";
import { channelService, type ChannelType } from "@/services/channel.service";
import {
  conversationService,
  type ConversationListItem,
} from "@/services/conversation.service";
import { finAiDeploymentService } from "@/services/fin-ai-deployment.service";
import { knowledgeStatsService } from "@/services/knowledge-stats.service";
import { reportService } from "@/services/report.service";
import type { SubscriptionStatus } from "@/services/subscription.service";
import { useAuthStore } from "@/stores/auth-store";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";

export interface DashboardInboxSnapshot {
  canViewAssigned: boolean;
  canViewQueue: boolean;
  canViewManagement: boolean;
  allConversations: number;
  assignedToMe: number;
  unassigned: number;
  escalated: number;
  needsInput: number;
  slaWarning: number;
  mentions: number;
  channels: {
    webWidget: number;
    email: number;
    social: number;
  };
  waitingList: ConversationListItem[];
  assignedList: ConversationListItem[];
  activeList: ConversationListItem[];
}

export interface DashboardChannelsSnapshot {
  total: number;
  active: number;
  activeTypes: ChannelType[];
}

export interface DashboardKnowledgeSnapshot {
  totalActive: number;
  finCount: number;
  helpcenterCount: number;
}

export interface DashboardFinAiSnapshot {
  enabled: boolean;
  mode: string;
}

export interface DashboardReportsSnapshot {
  newConversations7d: number;
  resolvedConversations7d: number;
}

export interface DashboardOverviewSnapshot {
  workspaceName: string | null;
  inbox: DashboardInboxSnapshot | null;
  channels: DashboardChannelsSnapshot | null;
  knowledge: DashboardKnowledgeSnapshot | null;
  finAi: DashboardFinAiSnapshot | null;
  reports: DashboardReportsSnapshot | null;
}

interface StoredWorkspaceEntry {
  id?: string;
  tenantId?: string;
  name?: string;
}

function readStoredWorkspaceName(tenantId: string): string | null {
  if (typeof window === "undefined" || !tenantId) return null;
  try {
    const raw = localStorage.getItem("workspaces");
    if (!raw) return null;
    const list = JSON.parse(raw) as unknown;
    if (!Array.isArray(list)) return null;
    const match = (list as StoredWorkspaceEntry[]).find(
      (item) => item?.id === tenantId || item?.tenantId === tenantId,
    );
    return typeof match?.name === "string" && match.name.trim() ? match.name.trim() : null;
  } catch {
    return null;
  }
}

const EMPTY_SNAPSHOT: DashboardOverviewSnapshot = {
  workspaceName: null,
  inbox: null,
  channels: null,
  knowledge: null,
  finAi: null,
  reports: null,
};

export function useDashboardOverview() {
  const tenantId = useActiveWorkspace();
  const tz = useWorkspaceTimezone();
  const user = useAuthStore((s) => s.user);
  const authInitialized = useAuthStore((s) => s.initialized);
  const memberId = user?.agentId || user?.id || "";

  const {
    hasPermission,
    canAny,
    canAccessRoute,
    isLoading: permissionsLoading,
  } = usePermissions();
  const { canViewReports } = useReportAccess();
  const {
    overview: subscriptionOverview,
    entitlements,
    loading: entitlementsLoading,
    hasFeature,
  } = useSubscriptionEntitlements();

  const readyToEvaluate =
    authInitialized && !permissionsLoading && !entitlementsLoading && Boolean(tenantId);

  const canViewAssigned = hasPermission(PERMISSIONS.inbox.viewAssigned);
  const canViewQueue = hasPermission(PERMISSIONS.inbox.viewQueue);
  const canViewManagement = hasPermission(PERMISSIONS.inbox.viewManagement);
  const canViewTeams = hasPermission(PERMISSIONS.inbox.viewTeams);

  const canLoadInbox = Boolean(
    readyToEvaluate &&
      memberId &&
      (canViewAssigned || canViewTeams || canViewQueue || canViewManagement) &&
      (!entitlements || hasFeature(PLAN_FEATURES.coreInbox)),
  );

  // ActionPermissionRegistry requires settings:messenger for /api/v1/channels/**
  const canLoadChannels = Boolean(readyToEvaluate && hasPermission("settings:messenger"));

  const canLoadKnowledge = Boolean(
    readyToEvaluate &&
      canAny([
        PERMISSIONS.knowledge.manageContent,
        PERMISSIONS.knowledge.draft,
        PERMISSIONS.knowledge.publish,
        PERMISSIONS.knowledge.manageFolders,
        PERMISSIONS.knowledge.manageSources,
        PERMISSIONS.knowledge.viewAnalytics,
      ]) &&
      (!entitlements || hasFeature(PLAN_FEATURES.knowledgeBase)),
  );

  const canLoadFinAi = Boolean(
    readyToEvaluate &&
      hasPermission(PERMISSIONS.automation.viewSettings) &&
      (!entitlements || hasFeature(PLAN_FEATURES.finAiAgent)),
  );

  // ReportAccessService explicitly enforces REPORTING feature entitlement on the backend.
  const canLoadReports = Boolean(
    readyToEvaluate &&
      canViewReports &&
      entitlements &&
      hasFeature(PLAN_FEATURES.reporting),
  );

  const requestKey = readyToEvaluate
    ? [
        tenantId,
        memberId,
        canLoadInbox ? "1" : "0",
        canViewAssigned ? "1" : "0",
        canViewQueue ? "1" : "0",
        canViewManagement ? "1" : "0",
        canLoadChannels ? "1" : "0",
        canLoadKnowledge ? "1" : "0",
        canLoadFinAi ? "1" : "0",
        canLoadReports ? "1" : "0",
        canLoadReports ? tz : "",
      ].join("|")
    : "";

  const [state, setState] = useState<{
    key: string;
    data: DashboardOverviewSnapshot;
  }>({
    key: "",
    data: EMPTY_SNAPSHOT,
  });

  useEffect(() => {
    if (!readyToEvaluate || !requestKey) return;

    let cancelled = false;

    async function loadOverview() {
      const today = todayInZone(tz);
      const sevenDaysAgo = shiftDate(today, -6);

      const [
        inboxRes,
        waitingRes,
        assignedRes,
        activeRes,
        channelsRes,
        knowledgeRes,
        finRes,
        reportsRes,
      ] = await Promise.all([
        canLoadInbox
          ? conversationService.getSidebarSummary(memberId, tenantId).catch(() => null)
          : Promise.resolve(null),
        canLoadInbox && canViewQueue
          ? conversationService.getUnassignedConversationsPaged(tenantId, 0, 4).catch(() => null)
          : Promise.resolve(null),
        canLoadInbox && canViewAssigned
          ? conversationService.getConversationsPaged(memberId, 0, 4).catch(() => null)
          : Promise.resolve(null),
        canLoadInbox && canViewManagement && !canViewQueue && !canViewAssigned
          ? conversationService.getActiveConversationsPaged(tenantId, 0, 4).catch(() => null)
          : Promise.resolve(null),
        canLoadChannels
          ? channelService.getChannelsByTenant(tenantId).catch(() => null)
          : Promise.resolve(null),
        canLoadKnowledge
          ? knowledgeStatsService.contentCounts().catch(() => null)
          : Promise.resolve(null),
        canLoadFinAi
          ? finAiDeploymentService.get({ suppressPlanUpgrade: true }).catch(() => null)
          : Promise.resolve(null),
        canLoadReports
          ? reportService.getOverview({ from: sevenDaysAgo, to: today, tz }, { background: true }).catch(() => null)
          : Promise.resolve(null),
      ]);

      if (cancelled) return;

      const counts = inboxRes?.counts ?? {};
      const inbox: DashboardInboxSnapshot | null = inboxRes
        ? {
            canViewAssigned,
            canViewQueue,
            canViewManagement,
            allConversations: counts.allConversations ?? 0,
            assignedToMe: counts.assignedToMe ?? 0,
            unassigned: counts.unassigned ?? 0,
            escalated: counts.escalated ?? 0,
            needsInput: counts.needsInput ?? 0,
            slaWarning: counts.slaWarning ?? 0,
            mentions: counts.mentions ?? 0,
            channels: {
              webWidget: counts.messenger ?? 0,
              email: counts.email ?? 0,
              social: counts.whatsapp ?? 0,
            },
            waitingList: waitingRes?.conversations ?? [],
            assignedList: assignedRes?.conversations ?? [],
            activeList: activeRes?.conversations ?? [],
          }
        : null;

      const channels: DashboardChannelsSnapshot | null = channelsRes
        ? {
            total: channelsRes.length,
            active: channelsRes.filter((item) => item.isActive).length,
            activeTypes: Array.from(
              new Set(channelsRes.filter((item) => item.isActive).map((item) => item.channelType)),
            ),
          }
        : null;

      const knowledge: DashboardKnowledgeSnapshot | null = knowledgeRes
        ? knowledgeRes.reduce<DashboardKnowledgeSnapshot>(
            (acc, item) => ({
              totalActive: acc.totalActive + (item.totalActive ?? 0),
              finCount: acc.finCount + (item.finCount ?? 0),
              helpcenterCount: acc.helpcenterCount + (item.helpcenterCount ?? 0),
            }),
            { totalActive: 0, finCount: 0, helpcenterCount: 0 },
          )
        : null;

      const finAi: DashboardFinAiSnapshot | null = finRes
        ? {
            enabled: Boolean(finRes.global_enabled),
            mode: finRes.mode || "UNCONFIGURED",
          }
        : null;

      const reports: DashboardReportsSnapshot | null = reportsRes
        ? {
            newConversations7d: reportsRes.newConversations ?? 0,
            resolvedConversations7d: reportsRes.resolvedConversations ?? 0,
          }
        : null;

      setState({
        key: requestKey,
        data: {
          workspaceName: readStoredWorkspaceName(tenantId),
          inbox,
          channels,
          knowledge,
          finAi,
          reports,
        },
      });
    }

    void loadOverview();

    return () => {
      cancelled = true;
    };
  }, [
    readyToEvaluate,
    requestKey,
    tenantId,
    memberId,
    canLoadInbox,
    canViewAssigned,
    canViewQueue,
    canViewManagement,
    canLoadChannels,
    canLoadKnowledge,
    canLoadFinAi,
    canLoadReports,
    tz,
  ]);

  const routeAccess = useMemo(() => {
    const allowedPlan = (feature: string | null) =>
      !feature || !entitlements || hasFeature(feature);

    return {
      inbox: canAccessRoute("/dashboard/inbox") && allowedPlan(PLAN_FEATURES.coreInbox),
      aiAgent: canAccessRoute("/dashboard/ai-agent") && allowedPlan(PLAN_FEATURES.finAiAgent),
      knowledge: canAccessRoute("/dashboard/knowledge") && allowedPlan(PLAN_FEATURES.knowledgeBase),
      reports: canAccessRoute("/dashboard/reports") && allowedPlan(PLAN_FEATURES.reporting),
      outbound: canAccessRoute("/dashboard/outbound") && allowedPlan(PLAN_FEATURES.outbound),
      contacts: canAccessRoute("/dashboard/contacts") && allowedPlan(PLAN_FEATURES.contactManagement),
      settings: canAccessRoute("/dashboard/settings"),
    };
  }, [canAccessRoute, entitlements, hasFeature]);

  const loading = Boolean(readyToEvaluate && state.key !== requestKey);
  const snapshot = state.key === requestKey ? state.data : EMPTY_SNAPSHOT;
  const firstName = user?.firstName?.trim() || user?.name?.trim()?.split(" ")[0] || "";

  return {
    loading,
    firstName,
    workspaceName: snapshot.workspaceName,
    planName: subscriptionOverview?.planName ?? entitlements?.planCode ?? null,
    subscriptionStatus: (subscriptionOverview?.status ?? null) as SubscriptionStatus | null,
    inbox: snapshot.inbox,
    channels: snapshot.channels,
    knowledge: snapshot.knowledge,
    finAi: snapshot.finAi,
    reports: snapshot.reports,
    routeAccess,
  };
}
