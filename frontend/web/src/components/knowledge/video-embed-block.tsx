import type { ComponentPropsWithoutRef, ReactNode } from "react";
import { parseVideoFence, type VideoEmbed } from "@/lib/video-embed";

const YOUTUBE_EMBED_BASE = "https://www.youtube.com/embed/";
const VIMEO_EMBED_BASE = "https://player.vimeo.com/video/";
const WISTIA_EMBED_BASE = "https://fast.wistia.net/embed/iframe/";

export function VideoEmbedBlock({ provider, id }: VideoEmbed) {
  if (provider === "asset") return null;
  if (provider === "youtube") {
    return (
      <div className="my-4 aspect-video w-full overflow-hidden rounded-lg bg-black">
        <iframe
          src={`${YOUTUBE_EMBED_BASE}${id}`}
          className="h-full w-full"
          allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
          allowFullScreen
          title="YouTube video"
        />
      </div>
    );
  }
  if (provider === "vimeo") {
    return (
      <div className="my-4 aspect-video w-full overflow-hidden rounded-lg bg-black">
        <iframe
          src={`${VIMEO_EMBED_BASE}${id}`}
          className="h-full w-full"
          allow="autoplay; fullscreen; picture-in-picture"
          allowFullScreen
          title="Vimeo video"
        />
      </div>
    );
  }
  if (provider === "wistia") {
    return (
      <div className="my-4 aspect-video w-full overflow-hidden rounded-lg bg-black">
        <iframe
          src={`${WISTIA_EMBED_BASE}${id}`}
          className="h-full w-full"
          allow="autoplay; fullscreen; picture-in-picture; encrypted-media"
          allowFullScreen
          title="Wistia video"
        />
      </div>
    );
  }
  return (
    <video controls className="my-4 w-full rounded-lg bg-black" src={id}>
      Trình duyệt của bạn không hỗ trợ phát video.
    </video>
  );
}

type VideoPreProps = ComponentPropsWithoutRef<"pre"> & { "data-video-fence"?: string };

function renderPreWithVideoEmbed(props: VideoPreProps, renderAsset?: (assetId: string) => ReactNode) {
  const { children, "data-video-fence": fenceContent, ...rest } = props;
  if (typeof fenceContent === "string") {
    const parsed = parseVideoFence(fenceContent);
    if (parsed) {
      if (parsed.provider === "asset") return renderAsset?.(parsed.id) ?? null;
      return <VideoEmbedBlock {...parsed} />;
    }
  }
  return <pre {...rest}>{children}</pre>;
}

export const videoAwareMarkdownComponents = { pre: (props: VideoPreProps) => renderPreWithVideoEmbed(props) };

export function createVideoMarkdownComponents(renderAsset: (assetId: string) => ReactNode) {
  return { pre: (props: VideoPreProps) => renderPreWithVideoEmbed(props, renderAsset) };
}
