"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Empty, Skeleton } from "antd";
import { knowledgePublicService, type PublicContentSummary } from "@/services/knowledge-public.service";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function snippet(body: string): string {
  const plain = body.replace(/[#*`_>[\]()]/g, " ").replace(/\s+/g, " ").trim();
  return plain.length > 160 ? `${plain.slice(0, 160)}…` : plain;
}

interface HelpCenterListPageProps {
  tenantId: string;
}

// Epic 5.2 -- knowledge-frontend-plan-v0.1.md §3.6. Phạm vi cố ý giới hạn:
// chỉ 2 trang đọc, không portal builder (không theme tuỳ biến/domain
// riêng/SEO nâng cao).
export function HelpCenterListPage({ tenantId }: HelpCenterListPageProps) {
  const [contents, setContents] = useState<PublicContentSummary[] | null>(null);
  const [error, setError] = useState(false);

  useEffect(() => {
    if (!UUID_RE.test(tenantId)) {
      setError(true);
      return;
    }
    knowledgePublicService
      .listContents(tenantId)
      .then(setContents)
      .catch(() => setError(true));
  }, [tenantId]);

  if (error) {
    return (
      <div className="mx-auto max-w-3xl px-4 py-16 text-center sm:px-6 lg:px-8">
        <h1 className="text-xl font-semibold text-slate-950">Help center not found</h1>
        <p className="mt-2 text-sm text-slate-500">This link is invalid or the workspace doesn&apos;t exist.</p>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-3xl px-4 py-12 sm:px-6 lg:px-8">
      <h1 className="text-3xl font-semibold tracking-tight text-slate-950">Help center</h1>
      <p className="mt-2 text-base text-slate-600">Browse articles and guides.</p>

      <div className="mt-10">
        {contents === null ? (
          <Skeleton active paragraph={{ rows: 6 }} />
        ) : contents.length === 0 ? (
          <Empty description="No articles yet" />
        ) : (
          <ul className="divide-y divide-black/5">
            {contents.map((content) => (
              <li key={content.id} className="py-5">
                <Link
                  href={`/help/${tenantId}/${content.id}`}
                  className="text-lg font-semibold text-slate-950 hover:text-slate-700"
                >
                  {content.title}
                </Link>
                <p className="mt-1 text-sm leading-6 text-slate-500">{snippet(content.body)}</p>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
