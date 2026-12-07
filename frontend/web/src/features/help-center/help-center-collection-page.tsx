"use client";

import { useEffect, useMemo, useState } from "react";
import { Empty, Skeleton } from "antd";
import { HelpCenterIcon } from "@/components/knowledge/help-center-icon";
import {
  knowledgePublicService,
  type HelpCenterCategory,
  type PublicContentSummary,
} from "@/services/knowledge-public.service";
import { HelpCenterShell } from "./help-center-shell";
import { HelpCenterBreadcrumb } from "./help-center-breadcrumb";
import { HelpCenterByline } from "./help-center-byline";
import { ArticleRows } from "./help-center-article-rows";
import { HelpCenterSidebar } from "./help-center-sidebar";
import { HelpCenterNotFound } from "./help-center-not-found";
import {
  UUID_RE,
  UNCATEGORIZED_SLUG,
  articleCountLabel,
  collectionIdFromSlug,
  sortByPublishedDesc,
} from "./help-center-shared";

interface HelpCenterCollectionPageProps {
  tenantId: string;
  collectionSlug: string;
}

export function HelpCenterCollectionPage({ tenantId, collectionSlug }: HelpCenterCollectionPageProps) {
  const [contents, setContents] = useState<PublicContentSummary[] | null>(null);
  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  const [fetchFailed, setFetchFailed] = useState(false);

  const isValidSlug = collectionSlug === UNCATEGORIZED_SLUG || UUID_RE.test(collectionSlug);
  const invalidParams = !UUID_RE.test(tenantId) || !isValidSlug;
  const error = invalidParams || fetchFailed;
  const folderId = collectionIdFromSlug(collectionSlug);

  useEffect(() => {
    if (invalidParams) return;
    knowledgePublicService
      .listContents(tenantId)
      .then(setContents)
      .catch(() => setFetchFailed(true));
    knowledgePublicService
      .listCategories(tenantId)
      .then(setCategories)
      .catch(() => setCategories([]));
  }, [tenantId, invalidParams]);

  const category = useMemo(
    () => categories?.find((c) => (c.folderId ?? null) === folderId) ?? null,
    [categories, folderId]
  );

  const items = useMemo(
    () => (contents ? sortByPublishedDesc(contents.filter((c) => (c.folderId ?? null) === folderId)) : []),
    [contents, folderId]
  );

  const isLoading = contents === null || categories === null;
  // A well-formed link to a collection that is gone, or no longer has any public article.
  const missing = !isLoading && !category && items.length === 0;

  if (error || missing) {
    return (
      <HelpCenterShell tenantId={tenantId} pageTitle="Collection not found">
        <HelpCenterNotFound
          tenantId={tenantId}
          title="Collection not found"
          description="This collection doesn't exist or has no published articles."
        />
      </HelpCenterShell>
    );
  }

  return (
    <HelpCenterShell tenantId={tenantId} pageTitle={category?.name ?? (isLoading ? undefined : "Collection")}>
      <div className="mx-auto w-full max-w-7xl px-4 py-8 sm:px-6 lg:grid lg:grid-cols-[15rem_minmax(0,1fr)] lg:gap-12 lg:px-8 lg:py-10">
        {!isLoading && contents && categories ? (
          <HelpCenterSidebar
            key={collectionSlug}
            tenantId={tenantId}
            categories={categories}
            contents={contents}
            activeFolderId={folderId}
          />
        ) : (
          <div className="hidden lg:block" />
        )}

        <div className="min-w-0 max-w-3xl">
          {isLoading ? (
            <Skeleton active paragraph={{ rows: 6 }} />
          ) : (
            <>
              <HelpCenterBreadcrumb tenantId={tenantId} trail={[{ label: category?.name ?? "Collection" }]} />

              <span className="mt-8 flex h-12 w-12 items-center justify-center rounded-xl bg-slate-100 text-slate-700">
                <HelpCenterIcon icon={category?.icon} className="h-6 w-6" />
              </span>
              <h1 className="mt-5 text-3xl font-semibold tracking-tight text-slate-950 sm:text-4xl">
                {category?.name ?? "Collection"}
              </h1>
              {category?.description && (
                <p className="mt-3 max-w-2xl text-base leading-7 text-slate-600">{category.description}</p>
              )}

              <div className="mt-5">
                <HelpCenterByline
                  name={category?.ownerName}
                  avatarUrl={category?.ownerAvatarUrl}
                  suffix={articleCountLabel(category?.articleCount ?? items.length)}
                />
              </div>

              <div className="mt-8">
                {items.length === 0 ? (
                  <Empty description="No articles in this collection yet" />
                ) : (
                  <ArticleRows tenantId={tenantId} items={items} />
                )}
              </div>
            </>
          )}
        </div>
      </div>
    </HelpCenterShell>
  );
}
