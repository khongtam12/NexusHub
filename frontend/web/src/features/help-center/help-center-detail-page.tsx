"use client";

import { useEffect, useState } from "react";
import { Skeleton } from "antd";
import ReactMarkdown from "react-markdown";
import { formatServerTime, fromNowServer } from "@/lib/datetime";
import {
  knowledgePublicService,
  type HelpCenterCategory,
  type PublicContentDetail,
} from "@/services/knowledge-public.service";
import { HelpCenterShell } from "./help-center-shell";
import { HelpCenterBreadcrumb, type Crumb } from "./help-center-breadcrumb";
import { HelpCenterByline } from "./help-center-byline";
import { UUID_RE, collectionHref } from "./help-center-shared";

interface HelpCenterDetailPageProps {
  tenantId: string;
  contentId: string;
}

export function HelpCenterDetailPage({ tenantId, contentId }: HelpCenterDetailPageProps) {
  const [content, setContent] = useState<PublicContentDetail | null>(null);
  // Tham so sai dinh dang la thu SUY RA DUOC tu props -- de o state roi set
  // trong effect chi tao them 1 luot render thua (va vi pham
  // react-hooks/set-state-in-effect). Chi loi TAI VE moi can state.
  const invalidParams = !UUID_RE.test(tenantId) || !UUID_RE.test(contentId);
  const [fetchFailed, setFetchFailed] = useState(false);
  const error = invalidParams || fetchFailed;
  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  // knowledge-helpcenter-ui-polish-plan-v0.1.md §4 P12 -- chuoi thoi gian
  // TUONG DOI phu thuoc "bay gio" nen khac nhau giua luot render phia server
  // va phia client. Tinh SAU KHI mount, neu khong se co canh bao hydration
  // (dung cach da xu ly `origin` o trang admin).
  const [relativeUpdatedAt, setRelativeUpdatedAt] = useState<string | null>(null);

  useEffect(() => {
    if (invalidParams) return;
    knowledgePublicService
      .getContent(tenantId, contentId)
      .then(setContent)
      .catch(() => setFetchFailed(true));
    knowledgePublicService
      .listCategories(tenantId)
      .then(setCategories)
      .catch(() => {
        /* bo qua breadcrumb neu loi */
      });
  }, [tenantId, contentId, invalidParams]);

  useEffect(() => {
    setRelativeUpdatedAt(fromNowServer(content?.updatedAt));
  }, [content?.updatedAt]);

  if (error) {
    return (
      <HelpCenterShell tenantId={tenantId}>
        <div className="mx-auto max-w-3xl px-4 py-16 text-center sm:px-6 lg:px-8">
          <h1 className="text-xl font-semibold text-slate-950">Article not found</h1>
          <p className="mt-2 text-sm text-slate-500">
            This article doesn&apos;t exist or is no longer published.
          </p>
        </div>
      </HelpCenterShell>
    );
  }

  if (!content) {
    return (
      <HelpCenterShell tenantId={tenantId}>
        <div className="mx-auto max-w-3xl px-4 py-12 sm:px-6 lg:px-8">
          <Skeleton active paragraph={{ rows: 8 }} />
        </div>
      </HelpCenterShell>
    );
  }

  // D32 -- khong tra duoc category (folder da xoa / bai khong co folder) thi
  // rut breadcrumb con 2 cap, KHONG doan ten.
  const category = categories?.find((c) => (c.folderId ?? null) === (content.folderId ?? null));
  const trail: Crumb[] = category
    ? [{ label: category.name, href: collectionHref(tenantId, category.folderId) }, { label: content.title }]
    : [{ label: content.title }];

  // Truoc khi mount, relativeUpdatedAt con null -- dung moc tuyet doi lam
  // ban du phong de dong nay khong nhay tu trong sang co.
  const updatedLabel = content.updatedAt
    ? `Updated ${relativeUpdatedAt ?? formatServerTime(content.updatedAt, "MMMM D, YYYY")}`
    : null;

  return (
    <HelpCenterShell tenantId={tenantId}>
      <div className="mx-auto w-full max-w-3xl px-4 py-10 sm:px-6 lg:px-8">
        <HelpCenterBreadcrumb tenantId={tenantId} trail={trail} />

        <h1 className="mt-8 text-3xl font-semibold tracking-tight text-slate-950">{content.title}</h1>

        <div className="mt-5">
          <HelpCenterByline
            name={content.authorName}
            avatarUrl={content.authorAvatarUrl}
            secondLine={updatedLabel}
            size={40}
          />
        </div>

        <article
          className="mt-10 text-base leading-7 text-slate-700
            [&_a]:text-slate-950 [&_a]:underline [&_a]:underline-offset-2
            [&_code]:rounded [&_code]:bg-slate-100 [&_code]:px-1 [&_code]:py-0.5 [&_code]:text-sm
            [&_h1]:mt-8 [&_h1]:text-2xl [&_h1]:font-semibold [&_h1]:text-slate-950
            [&_h2]:mt-8 [&_h2]:text-xl [&_h2]:font-semibold [&_h2]:text-slate-950
            [&_h3]:mt-6 [&_h3]:text-lg [&_h3]:font-semibold [&_h3]:text-slate-950
            [&_li]:mt-1 [&_ol]:mt-4 [&_ol]:list-decimal [&_ol]:pl-6
            [&_p]:mt-4 [&_pre]:mt-4 [&_pre]:overflow-x-auto [&_pre]:rounded-lg [&_pre]:bg-slate-950 [&_pre]:p-4 [&_pre]:text-slate-100
            [&_ul]:mt-4 [&_ul]:list-disc [&_ul]:pl-6"
        >
          <ReactMarkdown>{content.body}</ReactMarkdown>
        </article>
      </div>
    </HelpCenterShell>
  );
}
