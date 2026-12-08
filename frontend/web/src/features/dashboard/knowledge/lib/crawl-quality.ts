import type { QualityReason } from "@/services/knowledge-content.service";

/** Review-status filter value for crawled pages held back by the quality check. */
export const QUALITY_FLAGGED_FILTER = "QUALITY_FLAGGED";

/** Content list showing every crawled page that is waiting for a quality review. */
export const QUALITY_REVIEW_HREF = "/dashboard/knowledge/contents?review=quality";

interface ReasonCopy {
  label: string;
  description: string;
}

/** Why a crawled article was kept but held for review. */
export const QUALITY_REASONS: Record<QualityReason, ReasonCopy> = {
  LOGIN_REQUIRED: {
    label: "Sign-in required",
    description: "The page looks like a sign-in screen rather than an article.",
  },
  JS_REQUIRED: {
    label: "Needs JavaScript",
    description: "The page shows its content only with JavaScript, so little text was captured.",
  },
  BOT_CHALLENGE: {
    label: "Blocked by the site",
    description: "The site showed a bot check instead of the page.",
  },
  THIN_CONTENT: {
    label: "Very little text",
    description: "Only a few sentences were captured. Check that the page is a complete article.",
  },
  LINK_HEAVY: {
    label: "Mostly links",
    description: "The page is mostly a list of links, like a menu or index, rather than an article.",
  },
  DUPLICATE: {
    label: "Duplicate",
    description: "Another page in this source has the same text.",
  },
  VIDEO_ONLY: {
    label: "Video only",
    description: "The page has a video but no text the AI can read.",
  },
};

const SKIP_REASONS: Record<string, string> = {
  LOGIN_REQUIRED: "sign-in required",
  JS_REQUIRED: "need JavaScript",
  BOT_CHALLENGE: "blocked by the site",
  THIN_CONTENT: "too little text",
  LINK_HEAVY: "mostly links",
  DUPLICATE: "duplicates",
  VIDEO_ONLY: "video only",
  NOT_HTML: "not web pages",
  ROBOTS_DISALLOWED: "blocked by robots.txt",
  FILTERED: "excluded by URL rules",
};

/** "8 sign-in required · 2 too little text", most common first. */
export function describeSkipReasons(reasons?: Record<string, number> | null): string | null {
  if (!reasons) return null;
  const parts = Object.entries(reasons)
    .filter(([, count]) => count > 0)
    .sort(([, a], [, b]) => b - a)
    .map(([reason, count]) => `${count} ${SKIP_REASONS[reason] ?? reason.toLowerCase().replace(/_/g, " ")}`);
  return parts.length > 0 ? parts.join(" · ") : null;
}

const SYNC_ERRORS: Record<string, string> = {
  CRAWL_LOGIN_REQUIRED: "The page requires signing in, so its content could not be read.",
  CRAWL_JS_REQUIRED: "The page needs JavaScript to show its content, which the crawler cannot run.",
  CRAWL_BLOCKED: "The site blocked automated access to its pages.",
  CRAWL_ROBOTS_DISALLOWED: "The site's robots.txt does not allow these pages to be crawled.",
  CRAWL_NO_USEFUL_CONTENT: "No page had enough readable content to add to the knowledge base.",
};

/** A specific explanation for known error codes, otherwise the generic message from the server. */
export function syncErrorMessage(code?: string | null, fallback?: string | null): string | null {
  return (code && SYNC_ERRORS[code]) || fallback || null;
}
