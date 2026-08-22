"use client";

import { useCallback, useEffect, useState } from "react";
import { knowledgeStatsService, type ContentCountResponse } from "@/services/knowledge-stats.service";
import { knowledgeSourceService, type SourceResponse } from "@/services/knowledge-source.service";

// 5 nhóm cố định của trang Sources (knowledge-f2-sources-tabs-plan-v0.1.md
// §4.2/§4.3) -- 3 nhóm thủ công theo `type`, 2 nhóm nguồn ngoài theo
// `connectorKind` (cắt ngang trục `type`, vì contentType của 1 source cố
// định độc lập với connectorKind -- §2.4 tài liệu trên).
export type SourceGroupKind = "PUBLIC_ARTICLE" | "INTERNAL_ARTICLE" | "SNIPPET" | "WEBSITE" | "DOCUMENT";

export interface SourceGroup {
  kind: SourceGroupKind;
  // Chỉ có ý nghĩa cho WEBSITE/DOCUMENT -- số source đã tạo (kể cả chưa
  // sync lần nào), dùng để quyết định CTA "Sync or Import"/"Upload
  // document" (0 source) hay "Manage" (>=1 source). Luôn 0 cho 3 nhóm
  // thủ công (§4.2).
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
  };
}

function addCounts(target: SourceGroup, row: ContentCountResponse) {
  target.totalActive += row.totalActive;
  target.finCount += row.finCount;
  target.copilotCount += row.copilotCount;
  target.helpcenterCount += row.helpcenterCount;
}

// `content-counts` chỉ trả dòng cho (type, sourceId) ĐÃ có content -- nhóm
// trống không xuất hiện, không phải xuất hiện với số 0
// (knowledge-f2-sources-tabs-plan-v0.1.md §2.2/D4). Vì vậy luôn khởi tạo
// đủ khung 5 nhóm = 0 trước, rồi merge đè dữ liệu thật lên -- không được
// suy luận "vắng mặt trong response = ẩn nhóm".
function buildGroups(counts: ContentCountResponse[], sources: SourceResponse[]): Record<SourceGroupKind, SourceGroup> {
  const groups = emptyGroups();
  const connectorBySourceId = new Map(sources.map((s) => [s.id, s.connectorKind]));

  for (const row of counts) {
    if (row.sourceId == null) {
      // origin=MANUAL -- row.type luôn khớp 1 trong 3 khoá thủ công.
      addCounts(groups[row.type], row);
      continue;
    }
    const connectorKind = connectorBySourceId.get(row.sourceId);
    if (connectorKind === "WEBSITE_CRAWL") {
      addCounts(groups.WEBSITE, row);
    } else if (connectorKind === "PDF_UPLOAD") {
      addCounts(groups.DOCUMENT, row);
    }
    // Nguồn không tra được connectorKind (source đã bị xoá nhưng content
    // vẫn còn -- deleteSource() cố ý không xoá content đã tạo) hoặc thuộc
    // 4 connector OAuth "coming soon" -- không cộng vào nhóm nào, đúng
    // phạm vi F2 (không có card riêng cho connector OAuth, v0.2 §3 quyết
    // định #5).
  }

  for (const source of sources) {
    if (source.connectorKind === "WEBSITE_CRAWL") groups.WEBSITE.sourceCount += 1;
    else if (source.connectorKind === "PDF_UPLOAD") groups.DOCUMENT.sourceCount += 1;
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
