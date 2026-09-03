"use client";

import { useEffect, useState } from "react";
import { Progress, Tag } from "antd";
import { knowledgeSourceService, type SourceSyncRunResponse } from "@/services/knowledge-source.service";

interface SourceProgressCellProps {
  sourceId: string;
  runId: string;
  onDone: (run: SourceSyncRunResponse) => void;
}

// Giai đoạn E2 (knowledge-w1-master-execution-plan-v1.0.md, nối D7) -- poll
// GET /runs/{runId} mỗi 2s trong khi PENDING/RUNNING. Xác nhận #E2 của kế
// hoạch đòi thanh tiến độ "thật sự nhích, không đứng im rồi nhảy 100%" --
// dùng đúng % suy từ pagesFound/pagesFound thay vì animation giả, và mount
// 1 component RIÊNG mỗi lần sync (key=runId ở nơi gọi) để state cũ của run
// trước không lẫn vào run mới.
export function SourceProgressCell({ sourceId, runId, onDone }: SourceProgressCellProps) {
  const [run, setRun] = useState<SourceSyncRunResponse | null>(null);

  useEffect(() => {
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;

    const poll = async () => {
      try {
        const data = await knowledgeSourceService.getRun(sourceId, runId);
        if (cancelled) return;
        setRun(data);
        if (data.status === "PENDING" || data.status === "RUNNING") {
          timer = setTimeout(poll, 2000);
        } else {
          onDone(data);
        }
      } catch {
        // Lỗi mạng tạm thời -- thử lại, không coi run là xong.
        if (!cancelled) timer = setTimeout(poll, 2000);
      }
    };
    poll();

    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sourceId, runId]);

  if (!run) return <span className="text-xs text-slate-500">Starting…</span>;

  if (run.status === "PENDING") {
    return <Tag>Queued</Tag>;
  }

  const done = run.pagesCreated + run.pagesUpdated + run.pagesUnchanged + run.pagesSkipped + run.pagesFailed;
  const percent = run.pagesFound > 0 ? Math.round((done / run.pagesFound) * 100) : 0;

  return (
    <div className="min-w-[140px]">
      <Progress percent={percent} size="small" status="active" />
      <div className="text-xs text-slate-500">
        {done}/{run.pagesFound || "?"} pages
      </div>
    </div>
  );
}
