"use client";

import { useEffect, useMemo, useState } from "react";
import { Empty, Skeleton } from "antd";
import { FolderOutlined } from "@ant-design/icons";
import {
  knowledgePublicService,
  type HelpCenterCategory,
  type PublicContentSummary,
} from "@/services/knowledge-public.service";
import { HelpCenterShell } from "./help-center-shell";
import { HelpCenterBreadcrumb } from "./help-center-breadcrumb";
import { HelpCenterByline } from "./help-center-byline";
import { ArticleRows } from "./help-center-article-rows";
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

  return (
    <HelpCenterShell tenantId={tenantId}>
      <div className="mx-auto w-full max-w-5xl px-4 py-10 sm:px-6 lg:px-8">
        {error ? (
          <>
            <HelpCenterBreadcrumb tenantId={tenantId} trail={[{ label: "Collection" }]} />
            <p className="mt-8 text-sm text-slate-500">This collection link is invalid.</p>
          </>
        ) : isLoading ? (
          <Skeleton active paragraph={{ rows: 6 }} />
        ) : (
          <>
            <HelpCenterBreadcrumb
              tenantId={tenantId}
              trail={[{ label: category?.name ?? "Collection" }]}
            />

            <FolderOutlined className="mt-8 block text-2xl text-slate-700!" />
            <h1 className="mt-4 text-3xl font-semibold tracking-tight text-slate-950">
              {category?.name ?? "Collection"}
            </h1>

            <div className="mt-4">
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
    </HelpCenterShell>
  );
}
