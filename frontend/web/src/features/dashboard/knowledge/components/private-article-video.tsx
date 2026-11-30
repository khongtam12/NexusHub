"use client";

import { useEffect, useRef, useState } from "react";
import { knowledgeContentService } from "@/services/knowledge-content.service";

export function PrivateArticleVideo({ contentId, assetId }: { contentId: string; assetId: string }) {
  const [request, setRequest] = useState(0);
  const [grant, setGrant] = useState<{ url: string; expiresAt: string }>();
  const [failed, setFailed] = useState(false);
  const resume = useRef({ seconds: 0, playing: false });
  const retried = useRef(false);

  useEffect(() => {
    const abort = new AbortController();
    knowledgeContentService.getArticleVideoUrl(contentId, assetId, abort.signal)
      .then((result) => { if (!abort.signal.aborted) setGrant(result); })
      .catch(() => { if (!abort.signal.aborted) setFailed(true); });
    return () => abort.abort();
  }, [contentId, assetId, request]);

  const reload = () => {
    setFailed(false);
    setGrant(undefined);
    setRequest((value) => value + 1);
  };

  if (failed) return (
    <div className="my-4 text-sm" role="status">
      Không phát được video.{" "}
      <button type="button" className="underline" onClick={() => { retried.current = false; reload(); }}>
        Thử lại
      </button>
    </div>
  );
  if (!grant) return <p role="status">Đang chuẩn bị video…</p>;

  return (
    <video controls preload="metadata" className="my-4 w-full rounded-lg bg-black" src={grant.url}
      onPlay={() => { resume.current.playing = true; }}
      onPause={(event) => {
        if (!event.currentTarget.error) resume.current.playing = false;
      }}
      onEnded={() => { resume.current.playing = false; }}
      onTimeUpdate={(event) => { resume.current.seconds = event.currentTarget.currentTime; }}
      onSeeking={(event) => { resume.current.seconds = event.currentTarget.currentTime; }}
      onLoadedMetadata={(event) => {
        const video = event.currentTarget;
        if (resume.current.seconds > 0) video.currentTime = resume.current.seconds;
        if (resume.current.playing) void video.play().catch(() => {});
      }}
      onError={(event) => {
        if (!retried.current && (Date.now() >= Date.parse(grant.expiresAt) - 15_000
          || event.currentTarget.error?.code === 2)) {
          retried.current = true;
          reload();
        } else {
          setFailed(true);
        }
      }}
      onPlaying={() => { retried.current = false; }}
    />
  );
}
