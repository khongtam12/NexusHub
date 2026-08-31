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

// knowledge-helpcenter-ui-polish-plan-v0.1.md §3.2 (anh 2) + D30 -- trang
// mot category. Khong co endpoint public rieng cho 1 category: lay ca danh
// sach roi tim dung muc, va loc bai theo folderId phia client (§5.2) -- du o
// quy mo hien tai va khong no them be mat API cong khai.
export function HelpCenterCollectionPage({ tenantId, collectionSlug }: HelpCenterCollectionPageProps) {
  const [contents, setContents] = useState<PublicContentSummary[] | null>(null);
  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  const [fetchFailed, setFetchFailed] = useState(false);

  // D30 -- UNCATEGORIZED_SLUG khong phai UUID, phai loai tru truoc khi kiem
  // dinh dang, neu khong trang nhom ao se luon bao loi.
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

            <FolderOutlined className="mt-8 block text-2xl text-slate-700" />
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
                // Folder vua bi xoa hoac khong con bai nao cong khai -- trang
                // rong lich su, khong phai trang trang hay loi JS (bay P11).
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
