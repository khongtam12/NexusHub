"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Skeleton } from "antd";
import { ArrowLeftOutlined } from "@ant-design/icons";
import ReactMarkdown from "react-markdown";
import dayjs from "dayjs";
import { knowledgePublicService, type PublicContentSummary } from "@/services/knowledge-public.service";

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

interface HelpCenterDetailPageProps {
  tenantId: string;
  contentId: string;
}

export function HelpCenterDetailPage({ tenantId, contentId }: HelpCenterDetailPageProps) {
  const [content, setContent] = useState<PublicContentSummary | null>(null);
  const [error, setError] = useState(false);

  useEffect(() => {
    if (!UUID_RE.test(tenantId) || !UUID_RE.test(contentId)) {
      setError(true);
      return;
    }
    knowledgePublicService
      .getContent(tenantId, contentId)
      .then(setContent)
      .catch(() => setError(true));
  }, [tenantId, contentId]);

  if (error) {
    return (
      <div className="mx-auto max-w-3xl px-4 py-16 text-center sm:px-6 lg:px-8">
        <h1 className="text-xl font-semibold text-slate-950">Article not found</h1>
        <p className="mt-2 text-sm text-slate-500">This article doesn&apos;t exist or is no longer published.</p>
        <Link href={`/help/${tenantId}`} className="mt-6 inline-block text-sm font-medium text-slate-700 hover:text-slate-950">
          <ArrowLeftOutlined className="mr-1" /> Back to help center
        </Link>
      </div>
    );
  }

  if (!content) {
    return (
      <div className="mx-auto max-w-3xl px-4 py-12 sm:px-6 lg:px-8">
        <Skeleton active paragraph={{ rows: 8 }} />
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-3xl px-4 py-12 sm:px-6 lg:px-8">
      <Link href={`/help/${tenantId}`} className="text-sm font-medium text-slate-500 hover:text-slate-950">
        <ArrowLeftOutlined className="mr-1" /> Back to help center
      </Link>

      <h1 className="mt-4 text-3xl font-semibold tracking-tight text-slate-950">{content.title}</h1>
      {content.publishedAt && (
        <p className="mt-2 text-sm text-slate-500">Last updated {dayjs(content.publishedAt).format("MMMM D, YYYY")}</p>
      )}

      <article
        className="mt-8 text-base leading-7 text-slate-700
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
  );
}
