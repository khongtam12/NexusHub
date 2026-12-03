"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Skeleton } from "antd";
import ReactMarkdown from "react-markdown";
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
} from "@/services/knowledge-public.service";
import { HelpCenterShell } from "./help-center-shell";
import { HelpCenterBreadcrumb, type Crumb } from "./help-center-breadcrumb";
import { HelpCenterByline } from "./help-center-byline";
import { UUID_RE, collectionHref } from "./help-center-shared";
import { HelpCenterFeedback, useRecordHelpCenterView } from "./help-center-feedback";
import { HelpCenterFileCard } from "./help-center-file-card";
import { HelpCenterPdfViewer, useWideScreen } from "./help-center-pdf-viewer";

/**
 * Decision D1: below the original file of a file-based article, keep the extracted text in a collapsed
 * section (helps Help Center search and screen readers). Set to false to show the file alone.
 */
const SHOW_TEXT_VERSION = true;

const ARTICLE_TEXT_CLASS =
  "text-base leading-7 text-slate-700 [&_a]:text-slate-950 [&_a]:underline [&_a]:underline-offset-2 [&_code]:rounded [&_code]:bg-slate-100 [&_code]:px-1 [&_code]:py-0.5 [&_code]:text-sm [&_h1]:mt-8 [&_h1]:text-2xl [&_h1]:font-semibold [&_h1]:text-slate-950 [&_h2]:mt-8 [&_h2]:text-xl [&_h2]:font-semibold [&_h2]:text-slate-950 [&_h3]:mt-6 [&_h3]:text-lg [&_h3]:font-semibold [&_h3]:text-slate-950 [&_li]:mt-1 [&_ol]:mt-4 [&_ol]:list-decimal [&_ol]:pl-6 [&_p]:mt-4 [&_pre]:mt-4 [&_pre]:overflow-x-auto [&_pre]:rounded-lg [&_pre]:bg-slate-950 [&_pre]:p-4 [&_pre]:text-slate-100 [&_ul]:mt-4 [&_ul]:list-disc [&_ul]:pl-6";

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
  const attachments = content?.attachments;
  const isWideScreen = useWideScreen();
  const markdownComponents = useMemo(() => ({
    ...videoAwareMarkdownComponents,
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
      .catch(() => {
      });
  }, [tenantId, contentId, invalidParams]);

  useRecordHelpCenterView(tenantId, contentId, content !== null);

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

  const category = categories?.find((c) => (c.folderId ?? null) === (content.folderId ?? null));
  const trail: Crumb[] = category
    ? [{ label: category.name, href: collectionHref(tenantId, category.folderId) }, { label: content.title }]
    : [{ label: content.title }];

  const updatedLabel = content.updatedAt
    ? `Updated ${fromNowServer(content.updatedAt) ?? formatServerTime(content.updatedAt, "MMMM D, YYYY")}`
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
                <div className={`border-t border-slate-200 px-4 pb-4 ${ARTICLE_TEXT_CLASS}`}>
                  <ReactMarkdown rehypePlugins={[rehypeExtractVideoFence]} components={markdownComponents}>
                    {content.body}
                  </ReactMarkdown>
                </div>
              </details>
            )}
          </section>
        ) : (
        <article className={`mt-10 ${ARTICLE_TEXT_CLASS}`}>
          <ReactMarkdown rehypePlugins={[rehypeExtractVideoFence]} components={markdownComponents}>
            {content.body}
          </ReactMarkdown>
        </article>
        )}

        <HelpCenterFeedback tenantId={tenantId} contentId={contentId} />
      </div>
    </HelpCenterShell>
  );
}
