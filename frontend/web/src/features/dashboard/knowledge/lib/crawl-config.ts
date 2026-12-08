import type { CrawlMode, WebsiteCrawlConfig } from "@/services/knowledge-source.service";

export const MAX_ALLOWED_PAGES = 200;
export const MAX_ALLOWED_DEPTH = 5;

export const CRAWL_MODE_OPTIONS: { value: CrawlMode; label: string; description: string }[] = [
  { value: "SINGLE_PAGE", label: "Single page", description: "Only the single page at this URL." },
  {
    value: "SITEMAP",
    label: "Sitemap",
    description: "Reads sitemap.xml (or the Sitemap: line in robots.txt) to get the page list.",
  },
  {
    value: "CRAWL",
    label: "Crawl (follow links)",
    description: "Starts from this URL and follows links within the same site up to the set depth.",
  },
];

export interface WebsiteConfigFormValues {
  url?: string;
  mode?: CrawlMode;
  maxPages?: number;
  maxDepth?: number;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
}

export function buildWebsiteConfig(values: WebsiteConfigFormValues): WebsiteCrawlConfig {
  const url = (values.url ?? "").trim();
  if (!values.mode || values.mode === "SINGLE_PAGE") {
    return { url };
  }
  const config: WebsiteCrawlConfig = {
    url,
    mode: values.mode,
    maxPages: values.maxPages,
    pruneMissing: values.pruneMissing ?? false,
  };
  if (values.mode === "CRAWL") {
    config.maxDepth = values.maxDepth;
  }
  if (values.includePatterns && values.includePatterns.length > 0) {
    config.includePatterns = values.includePatterns;
  }
  if (values.excludePatterns && values.excludePatterns.length > 0) {
    config.excludePatterns = values.excludePatterns;
  }
  return config;
}

export function parseWebsiteConfig(configJson: string): WebsiteConfigFormValues {
  try {
    const parsed = JSON.parse(configJson) as Partial<WebsiteCrawlConfig>;
    return {
      url: parsed.url ?? "",
      mode: parsed.mode ?? "SINGLE_PAGE",
      maxPages: parsed.maxPages ?? 50,
      maxDepth: parsed.maxDepth ?? 3,
      includePatterns: parsed.includePatterns ?? [],
      excludePatterns: parsed.excludePatterns ?? [],
      pruneMissing: parsed.pruneMissing ?? false,
    };
  } catch {
    return { url: "", mode: "SINGLE_PAGE", maxPages: 50, maxDepth: 3, pruneMissing: false };
  }
}
