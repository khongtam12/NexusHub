"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Skeleton } from "antd";
import ReactMarkdown, { type ExtraProps } from "react-markdown";
import remarkGfm from "remark-gfm";
import rehypeSlug from "rehype-slug";
import { formatServerTime, fromNowServer } from "@/lib/datetime";
import { videoAwareMarkdownComponents } from "@/components/knowledge/video-embed-block";
import { createSignedMarkdownImageRenderer } from "@/components/knowledge/signed-markdown-images";
import { rehypeExtractVideoFence } from "@/lib/rehype-video-fence";
import { parseKnowledgeAttachmentReference } from "@/lib/knowledge-attachment-reference";
import type { ComponentPropsWithoutRef } from "react";
import {
  knowledgePublicService,
  type HelpCenterCategory,
  type PublicContentDetail,
  type PublicContentSummary,
} from "@/services/knowledge-public.service";
import { HelpCenterShell } from "./help-center-shell";
import { HelpCenterBreadcrumb, type Crumb } from "./help-center-breadcrumb";
import { HelpCenterByline } from "./help-center-byline";
import { UUID_RE, collectionHref } from "./help-center-shared";
import { HelpCenterFeedback, useRecordHelpCenterView } from "./help-center-feedback";
import { HelpCenterFileCard } from "./help-center-file-card";
import { HelpCenterPdfViewer, useWideScreen } from "./help-center-pdf-viewer";
import { HelpCenterSidebar } from "./help-center-sidebar";
import { HelpCenterToc, headingAnchorComponents, useArticleHeadings } from "./help-center-toc";
import { HelpCenterArticleFooter } from "./help-center-article-footer";
import { ARTICLE_TEXT_CLASS } from "./help-center-article-styles";
import { HelpCenterNotFound } from "./help-center-not-found";
import { BackToTop } from "./help-center-back-to-top";

/**
 * Decision D1: below the original file of a file-based article, keep the extracted text in a collapsed
 * section (helps Help Center search and screen readers). Set to false to show the file alone.
 */
const SHOW_TEXT_VERSION = true;

const REMARK_PLUGINS = [remarkGfm];
const REHYPE_PLUGINS = [rehypeSlug, rehypeExtractVideoFence];

interface HelpCenterDetailPageProps {
  tenantId: string;
  contentId: string;
}

export function HelpCenterDetailPage({ tenantId, contentId }: HelpCenterDetailPageProps) {
  return <HelpCenterArticle key={`${tenantId}:${contentId}`} tenantId={tenantId} contentId={contentId} />;
}

function HelpCenterArticle({ tenantId, contentId }: HelpCenterDetailPageProps) {
  const [content, setContent] = useState<PublicContentDetail | null>(null);
  const invalidParams = !UUID_RE.test(tenantId) || !UUID_RE.test(contentId);
  const [fetchFailed, setFetchFailed] = useState(false);
  const error = invalidParams || fetchFailed;
  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  const [contents, setContents] = useState<PublicContentSummary[] | null>(null);
  const articleRef = useRef<HTMLElement>(null);
  const attachments = content?.attachments;
  const isWideScreen = useWideScreen();
  const markdownComponents = useMemo(() => ({
    ...videoAwareMarkdownComponents,
    table: ({ node, ...props }: ComponentPropsWithoutRef<"table"> & ExtraProps) => {
      void node;
      return (
        <div className="mt-4 overflow-x-auto">
          <table {...props} />
        </div>
      );
    },
    a: ({ href, children }: ComponentPropsWithoutRef<"a">) => {
      const reference = parseKnowledgeAttachmentReference(href);
      if (!reference) return <a href={href}>{children}</a>;
      // Only files of this article's published version are listed; anything else stays a plain name.
      const file = reference.contentId === contentId
        ? attachments?.find((item) => item.id === reference.assetId)
        : undefined;
      if (!file) return <span>{children}</span>;
      return (
        <HelpCenterFileCard
          variant="inline"
          file={file}
          loadUrl={(mode) => knowledgePublicService.getAttachmentFileUrl(tenantId, contentId, file.id, mode)}
        />
      );
    },
    img: createSignedMarkdownImageRenderer((ids) => knowledgePublicService.getArticleImageUrls(tenantId, contentId, ids)),
  }), [tenantId, contentId, attachments]);
  const loadOriginalViewUrl = useCallback(
    (signal: AbortSignal) => knowledgePublicService.getOriginalFileUrl(tenantId, contentId, "view", signal),
    [tenantId, contentId],
  );

  useEffect(() => {
    if (invalidParams) return;
    knowledgePublicService
      .getContent(tenantId, contentId)
      .then(setContent)
      .catch(() => setFetchFailed(true));
    knowledgePublicService
      .listCategories(tenantId)
      .then(setCategories)
      .catch(() => setCategories([]));
    knowledgePublicService
      .listContents(tenantId)
      .then(setContents)
      .catch(() => setContents([]));
  }, [tenantId, contentId, invalidParams]);

  useRecordHelpCenterView(tenantId, contentId, content !== null);
  const headings = useArticleHeadings(articleRef, content && !content.originalFile ? content.body : undefined);

  if (error) {
    return (
      <HelpCenterShell tenantId={tenantId} pageTitle="Article not found">
        <HelpCenterNotFound
          tenantId={tenantId}
          title="Article not found"
          description="This article doesn't exist or is no longer published."
        />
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

  const category = categories?.find((c) => (c.folderId ?? null) === (content.folderId ?? null));
  const trail: Crumb[] = category
    ? [{ label: category.name, href: collectionHref(tenantId, category.folderId) }, { label: content.title }]
    : [{ label: content.title }];

  const updatedLabel = content.updatedAt
    ? `Updated ${fromNowServer(content.updatedAt) ?? formatServerTime(content.updatedAt, "MMMM D, YYYY")}`
    : null;

  const folderId = content.folderId ?? null;

  return (
    <HelpCenterShell tenantId={tenantId} pageTitle={content.title}>
      <div className="mx-auto w-full max-w-7xl px-4 py-8 sm:px-6 lg:grid lg:grid-cols-[15rem_minmax(0,1fr)] lg:gap-12 lg:px-8 lg:py-10 xl:grid-cols-[15rem_minmax(0,1fr)_13rem] print:block print:max-w-none print:p-0">
        {categories && contents ? (
          <HelpCenterSidebar
            tenantId={tenantId}
            categories={categories}
            contents={contents}
            activeFolderId={folderId}
            activeContentId={contentId}
          />
        ) : (
          <div className="hidden lg:block print:hidden" />
        )}

        <div className="min-w-0 max-w-3xl print:max-w-none">
          <div className="print:hidden">
            <HelpCenterBreadcrumb tenantId={tenantId} trail={trail} />
          </div>

          <h1 className="mt-6 text-3xl font-semibold tracking-tight text-slate-950 sm:text-4xl">{content.title}</h1>

          <div className="mt-5">
            <HelpCenterByline
              name={content.authorName}
              avatarUrl={content.authorAvatarUrl}
              secondLine={updatedLabel}
              size={40}
            />
          </div>

          {content.originalFile ? (
            <section className="mt-10 space-y-6" aria-label="Document">
              <HelpCenterFileCard
                file={content.originalFile}
                loadUrl={(mode) => knowledgePublicService.getOriginalFileUrl(tenantId, contentId, mode)}
              />
              {content.originalFile.previewable && content.originalFile.kind === "pdf" && isWideScreen && (
                <HelpCenterPdfViewer title={content.title} loadViewUrl={loadOriginalViewUrl} />
              )}
              {SHOW_TEXT_VERSION && content.body.trim() && (
                <details className="group rounded-xl border border-slate-200 bg-white">
                  <summary className="cursor-pointer select-none px-4 py-3 text-sm font-medium text-slate-700 hover:text-slate-950">
                    Text version
                    <span className="ml-2 text-xs font-normal text-slate-500">
                      Extracted automatically. Layout and images may be missing.
                    </span>
                  </summary>
                  <div className={`border-t border-slate-200 px-4 pb-4 pt-4 ${ARTICLE_TEXT_CLASS}`}>
                    <ReactMarkdown
                      remarkPlugins={REMARK_PLUGINS}
                      rehypePlugins={[rehypeExtractVideoFence]}
                      components={markdownComponents}
                    >
                      {content.body}
                    </ReactMarkdown>
                  </div>
                </details>
              )}
            </section>
          ) : (
            <article ref={articleRef} className={`mt-10 ${ARTICLE_TEXT_CLASS}`}>
              <ReactMarkdown
                remarkPlugins={REMARK_PLUGINS}
                rehypePlugins={REHYPE_PLUGINS}
                components={{ ...markdownComponents, ...headingAnchorComponents }}
              >
                {content.body}
              </ReactMarkdown>
            </article>
          )}

          <div className="print:hidden">
            <HelpCenterFeedback tenantId={tenantId} contentId={contentId} />

            {contents && (
              <HelpCenterArticleFooter tenantId={tenantId} contentId={contentId} folderId={folderId} contents={contents} />
            )}
          </div>
        </div>

        <div className="hidden xl:block print:hidden">
          <HelpCenterToc headings={headings} />
        </div>
      </div>
      <BackToTop />
    </HelpCenterShell>
  );
}
