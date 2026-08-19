import { useEffect, useMemo, useState } from "react";
import { membershipService } from "@/services/membership.service";
import { conversationService } from "@/services/conversation.service";
import { MentionableAgent } from "../types/mention.types";

interface UseMentionAgentsOptions {
  tenantId?: string;
  currentUserRole?: string;
  currentTeamInboxId?: string;
  query?: string;
}

export function useMentionAgents({
  tenantId,
  currentUserRole,
  currentTeamInboxId,
  query,
}: UseMentionAgentsOptions) {
  const [defaultAgents, setDefaultAgents] = useState<MentionableAgent[]>([]);
  const [searchResults, setSearchResults] = useState<MentionableAgent[]>([]);
  const [loading, setLoading] = useState(false);

  const mapTeammate = (item: any): MentionableAgent => ({
    id: item.agentId || item.id,
    name: item.name || item.fullName || item.email || "Agent",
    email: item.email,
    avatarUrl: item.avatarUrl || item.avatar,
    role: item.role,
    teams: item.teams,
  });

  const mapTeamMember = (item: any): MentionableAgent => ({
    id: item.memberId || item.userId || item.id,
    name: item.name || item.email || "Agent",
    email: item.email,
    avatarUrl: item.avatarUrl,
    role: "AGENT",
    teams: currentTeamInboxId ? [currentTeamInboxId] : [],
  });

  // 1. Fetch default teammates on mount/tenantId change (with a smaller limit)
  useEffect(() => {
    if (!tenantId) {
      setDefaultAgents([]);
      return;
    }

    let mounted = true;
    setLoading(true);

    const isManager = currentUserRole === "MANAGER" || currentUserRole === "ADMIN" || currentUserRole === "OWNER";

    if (currentTeamInboxId && !isManager) {
      // Standard Agent: Load teammates from the same team inbox
      conversationService
        .getMembersByInboxId(currentTeamInboxId)
        .then((items) => {
          if (!mounted) return;
          setDefaultAgents((items || []).map(mapTeamMember));
        })
        .catch(() => {
          if (mounted) setDefaultAgents([]);
        })
        .finally(() => {
          if (mounted) setLoading(false);
        });
    } else {
      // Manager/Admin or no inbox: Load workspace teammates
      membershipService
        .getTeammates(tenantId, { limit: 30 })
        .then((items) => {
          if (!mounted) return;
          setDefaultAgents((items || []).map(mapTeammate));
        })
        .catch(() => {
          if (mounted) setDefaultAgents([]);
        })
        .finally(() => {
          if (mounted) setLoading(false);
        });
    }

    return () => {
      mounted = false;
    };
  }, [tenantId, currentTeamInboxId, currentUserRole]);

  // 2. Debounced dynamic search when user types after @ (Only for Manager/Admin/Owner)
  useEffect(() => {
    const isManager = currentUserRole === "MANAGER" || currentUserRole === "ADMIN" || currentUserRole === "OWNER";
    if (!tenantId || !query || !isManager) {
      setSearchResults([]);
      return;
    }

    const handler = setTimeout(() => {
      setLoading(true);
      membershipService
        .getTeammates(tenantId, { query, limit: 10 })
        .then((items) => {
          const mapped = (items || []).map(mapTeammate);
          setSearchResults(mapped);
        })
        .catch(() => {
          setSearchResults([]);
        })
        .finally(() => {
          setLoading(false);
        });
    }, 300);

    return () => {
      clearTimeout(handler);
    };
  }, [tenantId, query, currentUserRole]);

  const mentionableAgents = useMemo(() => {
    const isManager = currentUserRole === "MANAGER" || currentUserRole === "ADMIN" || currentUserRole === "OWNER";

    if (!isManager) {
      // Standard Agent: Only allowed to mention colleagues in the same Team Inbox
      return defaultAgents;
    }

    // Manager/Admin: Merge searched results with default suggestions
    const merged = [...searchResults];
    const seenIds = new Set(merged.map((a) => a.id));

    for (const agent of defaultAgents) {
      if (!seenIds.has(agent.id)) {
        merged.push(agent);
        seenIds.add(agent.id);
      }
    }

    return merged;
  }, [defaultAgents, searchResults, currentUserRole]);

  return { mentionableAgents, loading };
}
