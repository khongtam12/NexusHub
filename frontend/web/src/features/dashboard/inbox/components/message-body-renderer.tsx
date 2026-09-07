"use client";

import DOMPurify from "dompurify";
import { Attachment, Message } from "@/services/message.service";

interface MessageBodyRendererProps {
  message: Message;
}

const buildCidUrlMap = (attachments: Attachment[]) =>
  new Map(
    attachments
      .filter((att) => att.content_id && att.file_url)
      .map((att) => [att.content_id!.replace(/^<|>$/g, ""), att.file_url!])
  );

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

  if (contentHtml) {
    const cidUrlMap = buildCidUrlMap(message.attachments || []);
    const sanitizedHtml = DOMPurify.sanitize(rewriteCidLinks(contentHtml, cidUrlMap), {
      USE_PROFILES: { html: true },
    });
    const htmlWithBlankTargets = addTargetBlankToLinks(sanitizedHtml);

    return (
      <div
        className="prose prose-slate max-w-none text-sm leading-relaxed bg-white text-slate-900 p-3.5 rounded-xl border border-slate-200/80 overflow-x-auto email-message-body [&_img]:max-w-full [&_img]:h-auto [&_table]:max-w-full"
        dangerouslySetInnerHTML={{ __html: htmlWithBlankTargets }}
      />
    );
  }

  return (
    <div className="text-xs leading-relaxed whitespace-pre-wrap break-words font-normal">
      {contentText || ""}
    </div>
  );
}
