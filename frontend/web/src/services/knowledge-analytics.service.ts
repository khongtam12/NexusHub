import { apiClient } from "./api";
import type { HelpCenterFeedbackReason } from "@/constants/help-center-feedback";

export interface ContentCitationRow {
  documentId: string;
  contentId: string | null;
  title: string | null;
  totalCitations: number;
  finCitations: number;
  copilotCitations: number;
  supportedRatio: number;
  unsupportedCount: number;
  conflictingCount: number;
}

export interface UncitedContentRow {
  contentId: string;
  title: string | null;
  finEnabled: boolean;
  copilotEnabled: boolean;
  publishedAt: string | null;
  updatedAt: string | null;
}

export interface KnowledgeAnalyticsOverview {
  finAnsweredTurns: number;
  handoffs: number;
  handoffRate: number | null;
  copilotSuggestions: number;
  newGapSuggestions: number;
}

export interface HelpCenterArticleStats {
  contentId: string;
  title: string | null;
  live: boolean;
  views: number;
  helpfulCount: number;
  notHelpfulCount: number;
  helpfulRatio: number | null;
}

export interface HelpCenterAnalytics {
  totalViews: number;
  totalHelpful: number;
  totalNotHelpful: number;
  helpfulRatio: number | null;
  articles: HelpCenterArticleStats[];
}

export interface HelpCenterArticleFeedback {
  contentId: string;
  notHelpfulCount: number;
  reasons: { reason: HelpCenterFeedbackReason | null; count: number }[];
  comments: { reason: HelpCenterFeedbackReason | null; comment: string; submittedAt: string }[];
}

function rangeParams(days?: number | null) {
  return days ? { params: { days } } : undefined;
}

class KnowledgeAnalyticsService {
  async getContentCitations(days?: number | null): Promise<ContentCitationRow[]> {
    const response = await apiClient.get<ContentCitationRow[]>(
      "/knowledge/ai/analytics/content-citations",
      rangeParams(days)
    );
    return response.data || [];
  }

  async getUncitedContents(days?: number | null): Promise<UncitedContentRow[]> {
    const response = await apiClient.get<UncitedContentRow[]>(
      "/knowledge/ai/analytics/uncited-contents",
      rangeParams(days)
    );
    return response.data || [];
  }

  async getOverview(days?: number | null): Promise<KnowledgeAnalyticsOverview> {
    const response = await apiClient.get<KnowledgeAnalyticsOverview>(
      "/knowledge/ai/analytics/overview",
      rangeParams(days)
    );
    return response.data;
  }

  async getHelpCenter(days?: number | null): Promise<HelpCenterAnalytics> {
    const response = await apiClient.get<HelpCenterAnalytics>("/knowledge/analytics/help-center", rangeParams(days));
    return response.data;
  }

  async getHelpCenterArticleFeedback(contentId: string, days?: number | null): Promise<HelpCenterArticleFeedback> {
    const response = await apiClient.get<HelpCenterArticleFeedback>(
      `/knowledge/analytics/help-center/${encodeURIComponent(contentId)}/feedback`,
      rangeParams(days)
    );
    return response.data;
  }
}

export const knowledgeAnalyticsService = new KnowledgeAnalyticsService();
