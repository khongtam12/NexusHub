"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { Attachment, PrivateChatAttachmentLink } from "@/services/message.service";
import {
  findAttachmentLink,
  isLinkExpired,
  loadAttachmentLinks,
  peekAttachmentLinks,
} from "../utils/signed-attachment-links";

/** Do not force another refresh for the same message sooner than this, so a broken file cannot loop. */
const MIN_FORCED_REFRESH_MS = 10_000;

/**
 * Signed links for one message's attachments. Loading starts when the element passed to `observe`
 * comes near the viewport, so a long history only signs what is actually shown.
 *
 * Pass `enabled = false` when nothing in the message needs a signed link.
 */
export function useSignedAttachmentLinks(messageId: string | undefined, enabled: boolean) {
  const [links, setLinks] = useState<PrivateChatAttachmentLink[] | undefined>(() =>
    messageId && enabled ? peekAttachmentLinks(messageId) : undefined,
  );
  const [failed, setFailed] = useState(false);
  const lastForced = useRef(0);
  const mounted = useRef(true);
  const observer = useRef<IntersectionObserver | null>(null);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      observer.current?.disconnect();
    };
  }, []);

  const load = useCallback(async (force = false) => {
    if (!messageId || !enabled) return undefined;
    try {
      const next = await loadAttachmentLinks(messageId, { force });
      if (mounted.current) {
        setLinks(next);
        setFailed(false);
      }
      return next;
    } catch {
      if (mounted.current) setFailed(true);
      return undefined;
    }
  }, [messageId, enabled]);

  /** Callback ref for the element whose visibility starts loading. */
  const observe = useCallback((element: Element | null) => {
    observer.current?.disconnect();
    observer.current = null;
    if (!element || !enabled) return;
    if (typeof IntersectionObserver === "undefined") {
      void load();
      return;
    }
    observer.current = new IntersectionObserver(([entry]) => {
      if (entry?.isIntersecting) {
        observer.current?.disconnect();
        void load();
      }
    }, { rootMargin: "200px" });
    observer.current.observe(element);
  }, [enabled, load]);

  /** Re-signs after a media element fails to load, at most once per MIN_FORCED_REFRESH_MS. */
  const refresh = useCallback(() => {
    const now = Date.now();
    if (now - lastForced.current < MIN_FORCED_REFRESH_MS) return;
    lastForced.current = now;
    void load(true);
  }, [load]);

  const linkFor = useCallback((attachment: Attachment, index: number) =>
    findAttachmentLink(links, attachment, index), [links]);

  /** A link that is valid right now, re-signing first if the cached one is about to expire. */
  const freshUrlFor = useCallback(async (attachment: Attachment, index: number) => {
    const current = findAttachmentLink(links, attachment, index);
    if (current && !isLinkExpired(current)) return current.url;
    const next = await load(true);
    return findAttachmentLink(next, attachment, index)?.url;
  }, [links, load]);

  return { observe, linkFor, freshUrlFor, refresh, loaded: links !== undefined, failed };
}
