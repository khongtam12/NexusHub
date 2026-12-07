"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Empty, Skeleton, Spin } from "antd";
import { RightOutlined } from "@ant-design/icons";
import { HelpCenterIcon } from "@/components/knowledge/help-center-icon";
import {
  knowledgePublicService,
  type HelpCenterCategory,
  type PublicContentSummary,
} from "@/services/knowledge-public.service";
import { HelpCenterShell } from "./help-center-shell";
import { ArticleRows } from "./help-center-article-rows";
import { UUID_RE, articleCountLabel, articleHref, collectionHref, sortByPublishedDesc } from "./help-center-shared";

const MIN_SEARCH_LENGTH = 2;
const SEARCH_DEBOUNCE_MS = 300;

interface HelpCenterListPageProps {
  tenantId: string;
  initialQuery?: string;
}

export function HelpCenterListPage({ tenantId, initialQuery = "" }: HelpCenterListPageProps) {
  const [contents, setContents] = useState<PublicContentSummary[] | null>(null);
  const invalidTenant = !UUID_RE.test(tenantId);
  const [fetchFailed, setFetchFailed] = useState(false);
  const error = invalidTenant || fetchFailed;
  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  const [searchTerm, setSearchTerm] = useState(initialQuery);
  const [searchResults, setSearchResults] = useState<{ term: string; items: PublicContentSummary[] } | null>(null);
  const [searchFailed, setSearchFailed] = useState(false);
  const [popular, setPopular] = useState<PublicContentSummary[]>([]);

  useEffect(() => {
    if (invalidTenant) return;
    knowledgePublicService
      .listContents(tenantId)
      .then(setContents)
      .catch(() => setFetchFailed(true));
    knowledgePublicService
      .listCategories(tenantId)
      .then(setCategories)
      .catch(() => {
      });
    knowledgePublicService
      .listPopular(tenantId)
      .then(setPopular)
      .catch(() => {
      });
  }, [tenantId, invalidTenant]);

  const trimmedTerm = searchTerm.trim();
  const isSearching = trimmedTerm.length > 0;
  const tooShort = isSearching && trimmedTerm.length < MIN_SEARCH_LENGTH;

  useEffect(() => {
    if (invalidTenant || trimmedTerm.length < MIN_SEARCH_LENGTH) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      knowledgePublicService
        .searchContents(tenantId, trimmedTerm, controller.signal)
        .then((items) => {
          setSearchResults({ term: trimmedTerm, items });
          setSearchFailed(false);
        })
        .catch((err) => {
          if (controller.signal.aborted) return;
          console.error("Help center search failed", err);
          setSearchFailed(true);
        });
    }, SEARCH_DEBOUNCE_MS);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [tenantId, invalidTenant, trimmedTerm]);

  const resultsForTerm = searchResults?.term === trimmedTerm ? searchResults.items : null;
  const resultsStale = isSearching && !tooShort && resultsForTerm === null && !searchFailed;
  const visibleResults = resultsForTerm ?? searchResults?.items ?? [];

  if (error) {
    return (
      <HelpCenterShell tenantId={tenantId}>
        <div className="mx-auto max-w-3xl px-4 py-16 text-center sm:px-6 lg:px-8">
          <h2 className="text-xl font-semibold text-slate-950">Help center not found</h2>
          <p className="mt-2 text-sm text-slate-500">This link is invalid or the workspace doesn&apos;t exist.</p>
        </div>
      </HelpCenterShell>
    );
  }

  return (
    <HelpCenterShell
      tenantId={tenantId}
      variant="home"
      searchValue={searchTerm}
      onSearchChange={setSearchTerm}
    >
      <div className="mx-auto w-full max-w-5xl px-4 py-12 sm:px-6 lg:px-8">
        {contents === null ? (
          <Skeleton active paragraph={{ rows: 6 }} />
        ) : isSearching ? (
          tooShort ? (
            <p className="text-sm text-slate-500">Type at least {MIN_SEARCH_LENGTH} characters to search.</p>
          ) : searchFailed ? (
            <Empty description="Search is unavailable right now. Please try again." />
          ) : searchResults === null ? (
            <Skeleton active paragraph={{ rows: 4 }} />
          ) : (
            <>
              <p className="mb-4 flex items-center gap-2 text-sm text-slate-500">
                {visibleResults.length} {visibleResults.length === 1 ? "result" : "results"} for
                &ldquo;{searchResults.term}&rdquo;
                {resultsStale && <Spin size="small" />}
              </p>
              {visibleResults.length === 0 ? (
                <Empty description="No articles match your search" />
              ) : (
                <ArticleRows tenantId={tenantId} items={visibleResults} showSnippet highlight={searchResults.term} />
              )}
            </>
          )
        ) : contents.length === 0 ? (
          <Empty description="No articles yet" />
        ) : categories === null ? (
          <ArticleRows tenantId={tenantId} items={sortByPublishedDesc(contents)} />
        ) : (
          <div className="space-y-14">
            <section aria-labelledby="help-collections-heading">
              <h2 id="help-collections-heading" className="sr-only">
                Collections
              </h2>
              <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                {categories.map((category) => (
                  <li key={category.folderId ?? "uncategorized"}>
                    <CategoryCard tenantId={tenantId} category={category} />
                  </li>
                ))}
              </ul>
            </section>

            {popular.length > 0 && (
              <section aria-labelledby="help-popular-heading">
                <h2 id="help-popular-heading" className="text-lg font-semibold text-slate-950">
                  Popular articles
                </h2>
                <ul className="mt-4 grid gap-x-10 border-t border-slate-100 sm:grid-cols-2">
                  {popular.map((article) => (
                    <li key={article.id} className="border-b border-slate-100">
                      <Link
                        href={articleHref(tenantId, article.id)}
                        className="group flex items-center justify-between gap-4 py-3.5 text-sm text-slate-700 transition hover:text-slate-950"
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
        )}
      </div>
    </HelpCenterShell>
  );
}

function CategoryCard({ tenantId, category }: { tenantId: string; category: HelpCenterCategory }) {
  return (
    <Link
      href={collectionHref(tenantId, category.folderId)}
      className="group flex h-full flex-col rounded-2xl border border-slate-200 bg-white p-6 transition hover:-translate-y-0.5 hover:border-slate-300 hover:shadow-md"
    >
      <span className="flex h-11 w-11 items-center justify-center rounded-xl bg-slate-100 text-slate-700 transition group-hover:bg-slate-950 group-hover:text-white">
        <HelpCenterIcon icon={category.icon} className="h-5 w-5" />
      </span>
      <h3 className="mt-5 text-base font-semibold text-slate-950">{category.name}</h3>
      {category.description && (
        <p className="mt-1.5 line-clamp-2 text-sm leading-6 text-slate-600">{category.description}</p>
      )}
      <p className="mt-auto pt-4 text-sm text-slate-400">{articleCountLabel(category.articleCount)}</p>
    </Link>
  );
}
