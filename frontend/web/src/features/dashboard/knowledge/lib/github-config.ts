import type { GithubSourceConfig } from "@/services/knowledge-source.service";

// Giai đoạn B4 (knowledge-b4-github-connector-plan-v0.1.md §2) -- cùng khuôn
// crawl-config.ts (WEBSITE_CRAWL): build/parse tách riêng, dùng chung giữa
// create-source-modal.tsx và edit-source-modal.tsx.

export interface GithubConfigFormValues {
  owner?: string;
  repo?: string;
  branch?: string;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md) --
  // để trống = backend tự dùng trần cứng MAX_ALLOWED_FILES (200).
  maxFiles?: number;
}

const DEFAULT_BRANCH = "main";
// Giai đoạn B7 -- tái dùng ĐÚNG con số của Website (MAX_ALLOWED_PAGES),
// không tự bịa số riêng cho GitHub.
export const MAX_ALLOWED_GITHUB_FILES = 200;

// Không gửi patterns rỗng (backend tự áp mặc định [".md",".mdx"] nếu thiếu
// includePatterns -- gửi mảng rỗng sẽ vô tình HIỂU LÀ "không lọc gì", khác
// nghĩa với "không gửi field").
export function buildGithubConfig(values: GithubConfigFormValues): GithubSourceConfig {
  const config: GithubSourceConfig = {
    owner: (values.owner ?? "").trim(),
    repo: (values.repo ?? "").trim(),
    branch: (values.branch ?? DEFAULT_BRANCH).trim() || DEFAULT_BRANCH,
  };
  if (values.includePatterns && values.includePatterns.length > 0) {
    config.includePatterns = values.includePatterns;
  }
  if (values.excludePatterns && values.excludePatterns.length > 0) {
    config.excludePatterns = values.excludePatterns;
  }
  if (values.pruneMissing) {
    config.pruneMissing = true;
  }
  if (values.maxFiles != null) {
    config.maxFiles = values.maxFiles;
  }
  return config;
}

export function parseGithubConfig(configJson: string): GithubConfigFormValues {
  try {
    const parsed = JSON.parse(configJson) as Partial<GithubSourceConfig>;
    return {
      owner: parsed.owner ?? "",
      repo: parsed.repo ?? "",
      branch: parsed.branch ?? DEFAULT_BRANCH,
      includePatterns: parsed.includePatterns ?? [],
      excludePatterns: parsed.excludePatterns ?? [],
      pruneMissing: parsed.pruneMissing ?? false,
      maxFiles: parsed.maxFiles,
    };
  } catch {
    return { owner: "", repo: "", branch: DEFAULT_BRANCH, pruneMissing: false };
  }
}
