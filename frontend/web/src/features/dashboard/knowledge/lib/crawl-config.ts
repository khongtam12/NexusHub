import type { CrawlMode, WebsiteCrawlConfig } from "@/services/knowledge-source.service";

// Giai đoạn E (knowledge-w1-master-execution-plan-v1.0.md) -- dùng chung
// giữa create-source-modal.tsx (wizard tạo mới, E1) và edit-source-modal.tsx
// (E3), tránh 2 nơi định nghĩa lệch nhau về trần cứng/nhãn chế độ crawl.
// Trần cứng khớp CrawlConfig.java (backend) -- vượt là 400, không tự cắt.
export const MAX_ALLOWED_PAGES = 200;
export const MAX_ALLOWED_DEPTH = 5;

export const CRAWL_MODE_OPTIONS: { value: CrawlMode; label: string; description: string }[] = [
  { value: "SINGLE_PAGE", label: "Single page", description: "Chỉ đúng 1 trang tại URL này." },
  {
    value: "SITEMAP",
    label: "Sitemap",
    description: "Đọc sitemap.xml (hoặc dòng Sitemap: trong robots.txt) để lấy danh sách trang.",
  },
  {
    value: "CRAWL",
    label: "Crawl (follow links)",
    description: "Bắt đầu từ URL này, tự đi theo link trong cùng site tới độ sâu đã đặt.",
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

// Không gửi field không áp dụng (maxDepth vô nghĩa với SITEMAP, patterns
// rỗng thì bỏ hẳn thay vì gửi mảng rỗng) -- và giữ đúng hình dạng tối giản
// {"url": ...} cho SINGLE_PAGE, khớp nguồn tạo trước Giai đoạn D.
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

// Đọc config JSON hiện có của 1 source (edit-source-modal.tsx) -- an toàn
// với config cũ trước Giai đoạn D (chỉ có {"url": ...}, không có mode).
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
