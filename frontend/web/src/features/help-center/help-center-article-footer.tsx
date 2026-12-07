"use client";

import { useMemo } from "react";
import Link from "next/link";
import { LeftOutlined, RightOutlined } from "@ant-design/icons";
import type { PublicContentSummary } from "@/services/knowledge-public.service";
import { articleHref, sortByPublishedDesc } from "./help-center-shared";

const MAX_RELATED = 5;

interface HelpCenterArticleFooterProps {
  tenantId: string;
  contentId: string;
  folderId: string | null;
  contents: PublicContentSummary[];
}

/** Previous/next in the collection (same order as the sidebar), other articles of it, and a way back. */
export function HelpCenterArticleFooter({ tenantId, contentId, folderId, contents }: HelpCenterArticleFooterProps) {
  const { previous, next, related } = useMemo(() => {
    const siblings = sortByPublishedDesc(contents.filter((c) => (c.folderId ?? null) === folderId));
    const index = siblings.findIndex((c) => c.id === contentId);
    const prev = index > 0 ? siblings[index - 1] : null;
    const following = index >= 0 && index < siblings.length - 1 ? siblings[index + 1] : null;
    const shown = new Set([contentId, prev?.id, following?.id]);
    return {
      previous: prev,
      next: following,
      related: siblings.filter((c) => !shown.has(c.id)).slice(0, MAX_RELATED),
    };
  }, [contents, contentId, folderId]);

  return (
    <div className="mt-12 space-y-10">
      {(previous || next) && (
        <nav aria-label="More in this collection" className="grid gap-3 sm:grid-cols-2">
          {previous ? (
            <PagerLink tenantId={tenantId} article={previous} direction="previous" />
          ) : (
            <span className="hidden sm:block" />
          )}
          {next && <PagerLink tenantId={tenantId} article={next} direction="next" />}
        </nav>
      )}

      {related.length > 0 && (
        <section aria-labelledby="help-related-heading">
          <h2 id="help-related-heading" className="text-base font-semibold text-slate-950">
            Related articles
          </h2>
          <ul className="mt-3 divide-y divide-slate-100 border-y border-slate-100">
            {related.map((article) => (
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

      <section className="rounded-xl bg-slate-50 px-6 py-5">
        <h2 className="text-base font-semibold text-slate-950">Still need help?</h2>
        <p className="mt-1 text-sm text-slate-600">
          Try searching with different words, or{" "}
          <Link href={`/help/${tenantId}`} className="font-medium text-slate-950 underline underline-offset-2">
            browse all collections
          </Link>
          .
        </p>
      </section>
    </div>
  );
}

function PagerLink({
  tenantId,
  article,
  direction,
}: {
  tenantId: string;
  article: PublicContentSummary;
  direction: "previous" | "next";
}) {
  const isNext = direction === "next";
  return (
    <Link
      href={articleHref(tenantId, article.id)}
      rel={isNext ? "next" : "prev"}
      className={`group flex flex-col gap-1 rounded-xl border border-slate-200 px-5 py-4 transition hover:border-slate-300 hover:shadow-sm ${
        isNext ? "items-end text-right sm:col-start-2" : "items-start"
      }`}
    >
      <span className="flex items-center gap-1.5 text-xs font-medium uppercase tracking-wider text-slate-400">
        {!isNext && <LeftOutlined className="text-[10px]" />}
        {isNext ? "Next" : "Previous"}
        {isNext && <RightOutlined className="text-[10px]" />}
      </span>
      <span className="line-clamp-2 text-sm font-medium text-slate-900 group-hover:text-slate-950">{article.title}</span>
    </Link>
  );
}
