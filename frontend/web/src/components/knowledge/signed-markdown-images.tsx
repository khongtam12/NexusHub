"use client";

import { type ComponentPropsWithoutRef, useEffect, useRef, useState } from "react";

const ASSET_PATH = /^\/api\/v1\/knowledge\/media\/([\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12})$/i;
const BATCH_SIZE = 25;
type Lease = { url: string; expiresAt: number };
type ResolveImage = (assetId: string, failedUrl?: string) => Promise<Lease | undefined>;
type CacheEntry = { promise: Promise<Lease | undefined>; lease?: Lease };
type LoadLinks = (assetIds: string[]) => Promise<Record<string, { url: string; expiresAt: string }>>;

function parseLease(value?: { url: string; expiresAt: string }): Lease | undefined {
  if (!value) return;
  try {
    const url = new URL(value.url);
    const expiresAt = Date.parse(value.expiresAt);
    if (url.protocol === "https:" && !url.username && !url.password && expiresAt > Date.now()) {
      return { url: url.href, expiresAt };
    }
  } catch {
    // Invalid URLs are treated as unavailable, never used as image sources.
  }
}

function batchImageLinks(loadLinks: LoadLinks): ResolveImage {
  const cache = new Map<string, CacheEntry>();
  const pending = new Map<string, (lease?: Lease) => void>();
  let timer: ReturnType<typeof setTimeout> | undefined;

  async function flush() {
    timer = undefined;
    const entries = [...pending];
    pending.clear();
    for (let i = 0; i < entries.length; i += BATCH_SIZE) {
      const batch = entries.slice(i, i + BATCH_SIZE);
      try {
        const links = await loadLinks(batch.map(([id]) => id));
        batch.forEach(([id, resolve]) => resolve(parseLease(links[id])));
      } catch {
        batch.forEach(([, resolve]) => resolve());
      }
    }
  }

  return (id, failedUrl) => {
    const current = cache.get(id);
    if (current && (!current.lease ||
      (current.lease.url !== failedUrl && current.lease.expiresAt > Date.now() + 1_000))) {
      return current.promise;
    }
    let finish!: (lease?: Lease) => void;
    const entry: CacheEntry = { promise: new Promise((resolve) => { finish = resolve; }) };
    cache.set(id, entry);
    pending.set(id, (lease) => {
      if (lease) entry.lease = lease;
      else cache.delete(id);
      finish(lease);
    });
    if (timer === undefined) timer = setTimeout(() => void flush(), 25);
    return entry.promise;
  };
}

function ExtractedImage({ assetId, alt, title, resolveImage }: {
  assetId: string;
  alt?: string;
  title?: string;
  resolveImage: ResolveImage;
}) {
  const anchor = useRef<HTMLSpanElement>(null);
  const retried = useRef(false);
  const [url, setUrl] = useState<string>();
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const node = anchor.current;
    if (!node) return;
    let active = true;
    const load = () => void resolveImage(assetId).then((link) => {
      if (!active) return;
      if (link) setUrl(link.url);
      else setFailed(true);
    });
    const observer = new IntersectionObserver(([entry]) => {
      if (!entry.isIntersecting) return;
      observer.disconnect();
      load();
    }, { rootMargin: "200px" });
    observer.observe(node);
    return () => {
      active = false;
      observer.disconnect();
    };
  }, [assetId, resolveImage]);

  return (
    <span ref={anchor} className="inline-block min-h-12 min-w-12">
      {failed ? (
        <span className="text-sm text-slate-400">Couldn't load image{alt ? `: ${alt}` : ""}.</span>
      ) : url ? (
        // Native image rendering uses the S3 signature unchanged.
        // eslint-disable-next-line @next/next/no-img-element
        <img src={url} alt={alt ?? ""} title={title} referrerPolicy="no-referrer" onError={() => {
          if (retried.current) {
            setFailed(true);
            return;
          }
          retried.current = true;
          void resolveImage(assetId, url).then((link) => {
            if (link && link.url !== url) setUrl(link.url);
            else setFailed(true);
          });
        }} />
      ) : null}
    </span>
  );
}

export function createSignedMarkdownImageRenderer(loadLinks: LoadLinks) {
  const resolveImage = batchImageLinks(loadLinks);
  return function RenderImage({ src, alt, title, width, height }: ComponentPropsWithoutRef<"img">) {
    const assetId = typeof src === "string" ? ASSET_PATH.exec(src)?.[1] : undefined;
    if (assetId) return <ExtractedImage key={assetId} assetId={assetId} alt={alt} title={title} resolveImage={resolveImage} />;
    // Do not change normal Markdown images.
    // eslint-disable-next-line @next/next/no-img-element
    return <img src={src} alt={alt ?? ""} title={title} width={width} height={height} loading="lazy" />;
  };
}
