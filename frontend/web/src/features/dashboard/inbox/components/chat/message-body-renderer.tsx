"use client";

import DOMPurify from "dompurify";
import Linkify from "linkify-react";
import { Info } from "lucide-react";
import {
  Attachment,
  Message,
  PrivateChatAttachmentLink,
  isPrivateChatAttachment,
  needsSignedAttachmentUrl,
} from "@/services/message.service";
import { useSignedAttachmentLinks } from "../../hooks/use-signed-attachment-links";

interface UnsupportedNotice {
  title: string;
  description: string;
}

function getUnsupportedNotice(content?: string): UnsupportedNotice | null {
  const normalized = content?.trim().toLowerCase();
  if (!normalized) return null;
  if (normalized === "[unsupported instagram message]") {
    return {
      title: "Viewable only in the Instagram app",
      description: "The customer sent a message type (such as live location, view-once media, or music) that isn't supported here.",
    };
  }
  if (normalized === "[unsupported facebook message]" || normalized === "[unsupported content]") {
    return {
      title: "Viewable only in the original app",
      description: "The customer sent a message format that isn't supported for display here.",
    };
  }
  return null;
}

interface MessageBodyRendererProps {
  message: Message;
}

type LinkFor = (attachment: Attachment, index: number) => PrivateChatAttachmentLink | undefined;

const getAttachmentUrl = (attachment: Attachment, index: number, linkFor: LinkFor, s3BaseUrl?: string) => {
  if (isPrivateChatAttachment(attachment)) return linkFor(attachment, index)?.url ?? "";
  const legacyAttachment = attachment as unknown as Record<string, string>;
  const directUrl = attachment.file_url || legacyAttachment.fileUrl || legacyAttachment.url;

  if (directUrl) return directUrl;
  if (!attachment.storage_key || !s3BaseUrl) return "";

  return `${s3BaseUrl.replace(/\/$/, "")}/${attachment.storage_key.replace(/^\//, "")}`;
};

const buildCidUrlMap = (attachments: Attachment[], linkFor: LinkFor, s3BaseUrl?: string) => {
  const entries: Array<[string, string]> = [];

  attachments.forEach((attachment, index) => {
    const contentId = attachment.content_id?.replace(/^<|>$/g, "");
    const url = getAttachmentUrl(attachment, index, linkFor, s3BaseUrl);
    if (contentId && url) entries.push([contentId, url]);
  });

  return new Map(entries);
};

const plainTextLinkOptions = {
  target: "_blank",
  rel: "noopener noreferrer",
  className: "underline underline-offset-2 break-all hover:opacity-80",
};

const rewriteCidLinks = (html: string, cidUrlMap: Map<string, string>) =>
  html.replace(/cid:([^"' >]+)/g, (_match, cid) => cidUrlMap.get(cid) || `cid:${cid}`);

const addTargetBlankToLinks = (html: string) => {
  if (typeof window === "undefined") return html;

  const parser = new DOMParser();
  const doc = parser.parseFromString(html, "text/html");

  doc.querySelectorAll("a[href]").forEach((anchor) => {
    const href = anchor.getAttribute("href") || "";
    if (!href || href.startsWith("javascript:")) return;

    anchor.setAttribute("target", "_blank");
    anchor.setAttribute("rel", "noopener noreferrer");
  });

  return doc.body.innerHTML;
};

export function MessageBodyRenderer({ message }: MessageBodyRendererProps) {
  const contentHtml = message.content_html?.trim();
  const contentText = message.content?.trim();
  // Inline (cid:) images stored in the private bucket need signed links from message-service.
  const hasPrivateInlineImages = Boolean(contentHtml) && (message.attachments || []).some(
    (attachment) => Boolean(attachment.content_id) && isPrivateChatAttachment(attachment)
      && needsSignedAttachmentUrl(attachment),
  );
  const { observe, linkFor } = useSignedAttachmentLinks(message.id, hasPrivateInlineImages);

  if (contentHtml) {
    const cidUrlMap = buildCidUrlMap(
      message.attachments || [],
      linkFor,
      process.env.NEXT_PUBLIC_S3_BASE_URL
    );
    const sanitizedHtml = DOMPurify.sanitize(rewriteCidLinks(contentHtml, cidUrlMap), {
      USE_PROFILES: { html: true },
    });
    const htmlWithBlankTargets = addTargetBlankToLinks(sanitizedHtml);

    return (
      <div
        ref={observe}
        className="prose prose-slate max-w-none text-[13px] leading-relaxed bg-[#F8FAFC] text-slate-900 p-4 rounded-xl border border-white/15 shadow-sm overflow-x-auto email-message-body [&_img]:max-w-full [&_img]:h-auto [&_table]:max-w-full"
        dangerouslySetInnerHTML={{ __html: htmlWithBlankTargets }}
      />
    );
  }

  const unsupportedNotice = getUnsupportedNotice(contentText);
  if (unsupportedNotice) {
    return (
      <div className="flex items-start gap-2.5 rounded-xl border border-white/10 bg-white/[0.04] px-3 py-2.5 max-w-[320px]">
        <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-amber-500/15 text-amber-300">
          <Info className="h-3.5 w-3.5" />
        </span>
        <div className="min-w-0 space-y-0.5">
          <p className="text-xs font-medium text-slate-200 leading-snug">
            {unsupportedNotice.title}
          </p>
          <p className="text-[11px] text-slate-400 leading-relaxed">
            {unsupportedNotice.description}
          </p>
        </div>
      </div>
    );
  }

  return (
    <div className="text-[13px] leading-relaxed whitespace-pre-wrap break-words [overflow-wrap:anywhere] font-normal">
      <Linkify options={plainTextLinkOptions}>{contentText || ""}</Linkify>
    </div>
  );
}
