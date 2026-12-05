"use client";

import { useEffect, useState } from "react";
import { Progress, Tag } from "antd";
import { knowledgeSourceService, type SourceSyncRunResponse } from "@/services/knowledge-source.service";

interface SourceProgressCellProps {
  sourceId: string;
  runId: string;
  onDone: (run: SourceSyncRunResponse) => void;
}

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
        if (!cancelled) timer = setTimeout(poll, 2000);
      }
    };
    poll();

    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
    };
  }, [sourceId, runId]);

  if (!run) return <span className="text-xs text-slate-500">Starting…</span>;

  if (run.status === "PENDING") {
    return <Tag>Queued</Tag>;
  }

  const done = run.pagesCreated + run.pagesUpdated + run.pagesUnchanged + run.pagesSkipped + run.pagesFailed;
  // Pages skipped during discovery (robots.txt, URL rules) are counted in pagesSkipped but not in pagesFound.
  const percent = run.pagesFound > 0 ? Math.min(100, Math.round((done / run.pagesFound) * 100)) : 0;

  return (
    <div className="min-w-[140px]">
      <Progress percent={percent} size="small" status="active" />
      <div className="text-xs text-slate-500">
        {done}/{run.pagesFound || "?"} pages
      </div>
    </div>
  );
}
