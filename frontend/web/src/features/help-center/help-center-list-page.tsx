"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { Empty, Skeleton } from "antd";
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

interface HelpCenterListPageProps {
  tenantId: string;
  initialQuery?: string;
}

// Epic 5.2 -- knowledge-frontend-plan-v0.1.md §3.6, rut gon o
// knowledge-helpcenter-admin-plan-v0.1.md.
//
// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D31 -- trang chu gio CHI
// liet ke category (anh 1), khong con liet ke thang tung bai. Hai ngoai le
// deu co chu dich:
// - dang tim kiem -> hien ket qua bai viet;
// - endpoint categories loi -> roi ve liet ke bai PHANG, de KHONG BAO GIO
//   giau mat noi dung chi vi 1 endpoint hong (nguyen tac tu P6 cu).
export function HelpCenterListPage({ tenantId, initialQuery = "" }: HelpCenterListPageProps) {
  const [contents, setContents] = useState<PublicContentSummary[] | null>(null);
  const invalidTenant = !UUID_RE.test(tenantId);
  const [fetchFailed, setFetchFailed] = useState(false);
  const error = invalidTenant || fetchFailed;
  // null = chua tai xong HOAC tai loi -- ca 2 deu roi ve che do phang.
  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  const [searchTerm, setSearchTerm] = useState(initialQuery);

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
        /* giu null -- che do phang */
      });
  }, [tenantId, invalidTenant]);

  const filteredContents = useMemo(() => {
    if (!contents) return [];
    const term = searchTerm.trim().toLowerCase();
    if (!term) return contents;
    return contents.filter((c) => c.title.toLowerCase().includes(term));
  }, [contents, searchTerm]);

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

  const isSearching = searchTerm.trim().length > 0;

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
          <>
            <p className="mb-4 text-sm text-slate-500">
              {filteredContents.length} {filteredContents.length === 1 ? "result" : "results"} for
              &ldquo;{searchTerm.trim()}&rdquo;
            </p>
            {filteredContents.length === 0 ? (
              <Empty description="No articles match your search" />
            ) : (
              <ArticleRows tenantId={tenantId} items={sortByPublishedDesc(filteredContents)} />
            )}
          </>
        ) : contents.length === 0 ? (
          <Empty description="No articles yet" />
        ) : categories === null ? (
          // Che do phang -- categories chua tai xong hoac loi vinh vien.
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
