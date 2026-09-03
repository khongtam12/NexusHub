"use client";

import Link from "next/link";
import { RightOutlined } from "@ant-design/icons";
import type { PublicContentSummary } from "@/services/knowledge-public.service";

// knowledge-helpcenter-ui-polish-plan-v0.1.md §3.2 -- hang bai viet theo anh
// 2: 1 hang co vien, tieu de ben trai, mui ten ben phai. KHONG con doan
// trich (D36 da bo `body` khoi API danh sach).
export function ArticleRows({ tenantId, items }: { tenantId: string; items: PublicContentSummary[] }) {
  return (
    <ul className="space-y-3">
      {items.map((content) => (
        <li key={content.id}>
          <Link
            href={`/help/${tenantId}/${content.id}`}
            className="group flex items-center justify-between gap-4 rounded-xl border border-black/10 bg-white px-5 py-4 transition hover:border-black/25 hover:shadow-sm"
          >
            <span className="min-w-0 truncate text-base text-slate-900">{content.title}</span>
            <RightOutlined className="shrink-0 text-xs text-slate-300 transition group-hover:text-slate-600" />
          </Link>
        </li>
      ))}
    </ul>
  );
}
