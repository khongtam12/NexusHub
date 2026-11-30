const YOUTUBE_ID_RE = /^[A-Za-z0-9_-]{6,}$/;
const VIMEO_ID_RE = /^[0-9]+$/;

const YOUTUBE_HOSTS = new Set([
  "youtube.com",
  "www.youtube.com",
  "m.youtube.com",
  "youtu.be",
  "youtube-nocookie.com",
  "www.youtube-nocookie.com",
]);

const VIMEO_HOSTS = new Set(["vimeo.com", "www.vimeo.com", "player.vimeo.com"]);
const WISTIA_HOSTS = new Set(["fast.wistia.net", "fast.wistia.com"]);
const WISTIA_ID_RE = /^[A-Za-z0-9]{4,}$/;

export type VideoEmbed = { provider: "youtube" | "vimeo" | "wistia" | "file" | "asset"; id: string };

function firstSegment(pathname: string): string {
  const trimmed = pathname.startsWith("/") ? pathname.slice(1) : pathname;
  const slashIndex = trimmed.indexOf("/");
  return slashIndex >= 0 ? trimmed.slice(0, slashIndex) : trimmed;
}

export function normalizeVideoUrl(rawUrl: string): string | null {
  let url: URL;
  try {
    url = new URL(rawUrl.trim());
  } catch {
    return null;
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") return null;

  const host = url.hostname.toLowerCase();

  if (YOUTUBE_HOSTS.has(host)) {
    let id: string | null = null;
    if (host === "youtu.be") {
      id = firstSegment(url.pathname);
    } else if (url.pathname.startsWith("/embed/")) {
      id = firstSegment(url.pathname.slice("/embed/".length));
    } else if (url.pathname === "/watch") {
      id = url.searchParams.get("v");
    }
    return id && YOUTUBE_ID_RE.test(id) ? `youtube:${id}` : null;
  }

  if (VIMEO_HOSTS.has(host)) {
    const id =
      host === "player.vimeo.com"
        ? url.pathname.startsWith("/video/")
          ? firstSegment(url.pathname.slice("/video/".length))
          : null
        : firstSegment(url.pathname);
    return id && VIMEO_ID_RE.test(id) ? `vimeo:${id}` : null;
  }

  if (WISTIA_HOSTS.has(host)) {
    const id = url.pathname.startsWith("/embed/iframe/")
      ? firstSegment(url.pathname.slice("/embed/iframe/".length))
      : null;
    return id && WISTIA_ID_RE.test(id) ? `wistia:${id}` : null;
  }

  return null;
}

export function parseVideoFence(fenceContent: string): VideoEmbed | null {
  const trimmed = fenceContent.trim();
  const sep = trimmed.indexOf(":");
  if (sep <= 0) return null;
  const provider = trimmed.slice(0, sep);
  const value = trimmed.slice(sep + 1).trim();
  if (!value) return null;
  if (provider === "asset" && /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(value)) {
    return { provider, id: value };
  }
  if (provider === "youtube" || provider === "vimeo" || provider === "wistia" || provider === "file") {
    return { provider, id: value };
  }
  return null;
}
