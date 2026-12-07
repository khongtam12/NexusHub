"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { RightOutlined } from "@ant-design/icons";
import { knowledgePublicService, type PublicContentSummary } from "@/services/knowledge-public.service";
import { UUID_RE, articleHref } from "./help-center-shared";

interface HelpCenterNotFoundProps {
  tenantId: string;
  title: string;
  description: string;
  /** False when the Help Center itself is what failed: then home would only lead back here. */
  offerHome?: boolean;
}

/** A dead end turned into a next step: a way home, the search above, and the most read articles. */
export function HelpCenterNotFound({ tenantId, title, description, offerHome = true }: HelpCenterNotFoundProps) {
  const validTenant = offerHome && UUID_RE.test(tenantId);
  const [popular, setPopular] = useState<PublicContentSummary[]>([]);

  useEffect(() => {
    if (!validTenant) return;
    knowledgePublicService
      .listPopular(tenantId)
      .then(setPopular)
      .catch(() => {
      });
  }, [tenantId, validTenant]);

  return (
    <div className="mx-auto max-w-2xl px-4 py-16 text-center sm:px-6 lg:px-8">
      <p className="text-sm font-semibold text-slate-400">404</p>
      <h1 className="mt-2 text-2xl font-semibold tracking-tight text-slate-950">{title}</h1>
      <p className="mt-2 text-sm text-slate-500">{description}</p>
      {validTenant && (
        <>
          <p className="mt-1 text-sm text-slate-500">Try the search above, or start from the home page.</p>
          <Link
            href={`/help/${tenantId}`}
            className="mt-6 inline-flex rounded-lg bg-slate-950 px-4 py-2 text-sm font-medium text-white! transition hover:bg-slate-800"
          >
            Go to Help Center home
          </Link>
        </>
      )}

      {popular.length > 0 && (
        <section aria-labelledby="help-not-found-popular" className="mt-12 text-left">
          <h2 id="help-not-found-popular" className="text-sm font-semibold text-slate-950">
            Popular articles
          </h2>
          <ul className="mt-3 divide-y divide-slate-100 border-y border-slate-100">
            {popular.map((article) => (
              <li key={article.id}>
                <Link
                  href={articleHref(tenantId, article.id)}
                  className="group flex items-center justify-between gap-4 py-3 text-sm text-slate-700 transition hover:text-slate-950"
                >
                  <span className="min-w-0 truncate">{article.title}</span>
                  <RightOutlined className="shrink-0 text-[10px] text-slate-300! transition group-hover:text-slate-600!" />
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
