"use client";

import Link from "next/link";
import { RightOutlined } from "@ant-design/icons";
import type { PublicContentSummary } from "@/services/knowledge-public.service";

interface ArticleRowsProps {
  tenantId: string;
  items: PublicContentSummary[];
  // Kết quả tìm kiếm: hiện đoạn nội dung quanh chỗ khớp dưới tiêu đề.
  showSnippet?: boolean;
}

export function ArticleRows({ tenantId, items, showSnippet = false }: ArticleRowsProps) {
  return (
    <ul className="space-y-3">
      {items.map((content) => (
        <li key={content.id}>
          <Link
            href={`/help/${tenantId}/${content.id}`}
            className="group flex items-center justify-between gap-4 rounded-xl border border-black/10 bg-white px-5 py-4 transition hover:border-black/25 hover:shadow-sm"
          >
            <span className="min-w-0">
              <span className="block truncate text-base text-slate-900">{content.title}</span>
              {showSnippet && content.snippet && (
                <span className="mt-1 line-clamp-2 block text-sm text-slate-500">{content.snippet}</span>
              )}
            </span>
            <RightOutlined className="shrink-0 text-xs text-slate-300 transition group-hover:text-slate-600" />
          </Link>
        </li>
      ))}
    </ul>
  );
}
