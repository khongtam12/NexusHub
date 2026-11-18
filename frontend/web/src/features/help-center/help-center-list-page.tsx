"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Empty, Skeleton, Spin } from "antd";
import { FolderOutlined, RightOutlined } from "@ant-design/icons";
import {
  knowledgePublicService,
  type HelpCenterCategory,
  type PublicContentSummary,
} from "@/services/knowledge-public.service";
import { HelpCenterShell } from "./help-center-shell";
import { HelpCenterByline } from "./help-center-byline";
import { ArticleRows } from "./help-center-article-rows";
import { UUID_RE, articleCountLabel, collectionHref, sortByPublishedDesc } from "./help-center-shared";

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
  // Kết quả của từ khoá đã gửi lên server; null = đang chờ kết quả đầu tiên.
  const [searchResults, setSearchResults] = useState<{ term: string; items: PublicContentSummary[] } | null>(null);
  const [searchFailed, setSearchFailed] = useState(false);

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
  }, [tenantId, invalidTenant]);

  const trimmedTerm = searchTerm.trim();
  const isSearching = trimmedTerm.length > 0;
  const tooShort = isSearching && trimmedTerm.length < MIN_SEARCH_LENGTH;

  // Tìm phía server (tiêu đề + nội dung), debounce để không gọi API mỗi lần gõ phím.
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
      showHeadline
      searchValue={searchTerm}
      onSearchChange={setSearchTerm}
    >
      <div className="mx-auto w-full max-w-5xl px-4 py-10 sm:px-6 lg:px-8">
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
                <ArticleRows tenantId={tenantId} items={visibleResults} showSnippet />
              )}
            </>
          )
        ) : contents.length === 0 ? (
          <Empty description="No articles yet" />
        ) : categories === null ? (
          <ArticleRows tenantId={tenantId} items={sortByPublishedDesc(contents)} />
        ) : (
          <div className="space-y-4">
            {categories.map((category) => (
              <CategoryCard key={category.folderId ?? "uncategorized"} tenantId={tenantId} category={category} />
            ))}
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
      className="group flex items-start gap-5 rounded-2xl border border-black/10 bg-white px-6 py-6 transition hover:border-black/20 hover:shadow-sm"
    >
      <FolderOutlined className="mt-1 text-2xl text-slate-700" />
      <div className="min-w-0 flex-1">
        <h2 className="text-base font-semibold text-slate-950">{category.name}</h2>
        <div className="mt-3">
          <HelpCenterByline
            name={category.ownerName}
            avatarUrl={category.ownerAvatarUrl}
            suffix={articleCountLabel(category.articleCount)}
          />
        </div>
      </div>
      <RightOutlined className="mt-1 text-xs text-slate-300 transition group-hover:text-slate-600" />
    </Link>
  );
}
