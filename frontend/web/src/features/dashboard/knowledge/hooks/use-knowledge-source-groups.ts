"use client";

import { useCallback, useEffect, useState } from "react";
import { knowledgeStatsService, type ContentCountResponse } from "@/services/knowledge-stats.service";
import { knowledgeSourceService, type SourceResponse } from "@/services/knowledge-source.service";

export type SourceGroupKind = "PUBLIC_ARTICLE" | "INTERNAL_ARTICLE" | "SNIPPET" | "WEBSITE" | "DOCUMENT" | "GITHUB";

export interface SourceGroup {
  kind: SourceGroupKind;
  sourceCount: number;
  totalActive: number;
  finCount: number;
  copilotCount: number;
  helpcenterCount: number;
}

function emptyGroup(kind: SourceGroupKind): SourceGroup {
  return { kind, sourceCount: 0, totalActive: 0, finCount: 0, copilotCount: 0, helpcenterCount: 0 };
}

function emptyGroups(): Record<SourceGroupKind, SourceGroup> {
  return {
    PUBLIC_ARTICLE: emptyGroup("PUBLIC_ARTICLE"),
    INTERNAL_ARTICLE: emptyGroup("INTERNAL_ARTICLE"),
    SNIPPET: emptyGroup("SNIPPET"),
    WEBSITE: emptyGroup("WEBSITE"),
    DOCUMENT: emptyGroup("DOCUMENT"),
    GITHUB: emptyGroup("GITHUB"),
  };
}

function addCounts(target: SourceGroup, row: ContentCountResponse) {
  target.totalActive += row.totalActive;
  target.finCount += row.finCount;
  target.copilotCount += row.copilotCount;
  target.helpcenterCount += row.helpcenterCount;
}

function buildGroups(counts: ContentCountResponse[], sources: SourceResponse[]): Record<SourceGroupKind, SourceGroup> {
  const groups = emptyGroups();
  const connectorBySourceId = new Map(sources.map((s) => [s.id, s.connectorKind]));

  for (const row of counts) {
    if (row.sourceId == null) {
      addCounts(groups[row.type], row);
      continue;
    }
    const connectorKind = connectorBySourceId.get(row.sourceId);
    if (connectorKind === "WEBSITE_CRAWL") {
      addCounts(groups.WEBSITE, row);
    } else if (connectorKind === "PDF_UPLOAD") {
      addCounts(groups.DOCUMENT, row);
    } else if (connectorKind === "GITHUB") {
      addCounts(groups.GITHUB, row);
    }
  }

  for (const source of sources) {
    if (source.connectorKind === "WEBSITE_CRAWL") groups.WEBSITE.sourceCount += 1;
    else if (source.connectorKind === "PDF_UPLOAD") groups.DOCUMENT.sourceCount += 1;
    else if (source.connectorKind === "GITHUB") groups.GITHUB.sourceCount += 1;
  }

  return groups;
}

export function useKnowledgeSourceGroups() {
  const [groups, setGroups] = useState<Record<SourceGroupKind, SourceGroup>>(emptyGroups());
  const [isLoading, setIsLoading] = useState(true);

  const reload = useCallback(async () => {
    setIsLoading(true);
    try {
      const [counts, sources] = await Promise.all([
        knowledgeStatsService.contentCounts(),
        knowledgeSourceService.listSources(),
      ]);
      setGroups(buildGroups(counts, sources));
    } catch (err) {
      console.error("Failed to load source groups", err);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    reload();
  }, [reload]);

  return { groups, isLoading, reload };
}
