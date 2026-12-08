"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { channelService } from "@/services/channel.service";
import { membershipService } from "@/services/membership.service";
import { segmentService } from "@/services/segment.service";

export interface OutboundLookups {
  segmentName: (segmentId?: string | null) => string;
  senderName: (channelId?: string | null) => string;
  creatorName: (userId?: string | null) => string;
}

export function useOutboundLookups(tenantId: string, creatorIds: string[]): OutboundLookups {
  const [segments, setSegments] = useState<Record<string, string> | null>(null);
  const [senders, setSenders] = useState<Record<string, string> | null>(null);
  const [creators, setCreators] = useState<Record<string, string>>({});

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    segmentService
      .listSegments("CONTACT")
      .then((list) => {
        if (!cancelled) setSegments(Object.fromEntries(list.map((item) => [item.id, item.name])));
      })
      .catch(() => {
        if (!cancelled) setSegments({});
      });
    Promise.all([
      channelService.getEmailChannelsByTenant(tenantId).catch(() => []),
      channelService.getChannelsByType(tenantId, "TELEGRAM").catch(() => []),
    ]).then(([emails, telegrams]) => {
      if (cancelled) return;
      setSenders({
        ...Object.fromEntries(emails.map((item) => [item.id, item.displayName || item.mailboxEmail])),
        ...Object.fromEntries(telegrams.map((item) => [item.id, item.displayName])),
      });
    });
    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  const missingCreators = useMemo(
    () => Array.from(new Set(creatorIds.filter((id) => id && !(id in creators)))).sort(),
    [creatorIds, creators]
  );
  const missingKey = missingCreators.join(",");

  useEffect(() => {
    if (!tenantId || !missingKey) return;
    let cancelled = false;
    const ids = missingKey.split(",");
    membershipService
      .resolveTeammates(tenantId, ids)
      .catch(() => [])
      .then((people) => {
        if (cancelled) return;
        setCreators((prev) => {
          const next = { ...prev };
          ids.forEach((id) => {
            const person = people.find((item) => item.userId === id || item.id === id);
            next[id] = person?.name || person?.email || "";
          });
          return next;
        });
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, missingKey]);

  const segmentName = useCallback(
    (segmentId?: string | null) => {
      if (!segmentId) return "—";
      if (!segments) return "...";
      return segments[segmentId] ?? "Deleted segment";
    },
    [segments]
  );

  const senderName = useCallback(
    (channelId?: string | null) => {
      if (!channelId) return "—";
      if (!senders) return "...";
      return senders[channelId] ?? "Channel no longer active";
    },
    [senders]
  );

  const creatorName = useCallback((userId?: string | null) => (userId && creators[userId]) || "—", [creators]);

  return { segmentName, senderName, creatorName };
}
