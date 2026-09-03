import type { GithubSourceConfig } from "@/services/knowledge-source.service";


export interface GithubConfigFormValues {
  owner?: string;
  repo?: string;
  branch?: string;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  maxFiles?: number;
}

const DEFAULT_BRANCH = "main";
export const MAX_ALLOWED_GITHUB_FILES = 200;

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
