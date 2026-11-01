import { apiClient, type ApiResponse } from "./api";

export interface ReportQuery {
  from: string;
  to: string;
  tz: string;
  inboxId?: string;
  channelType?: string;
  agentId?: string;
}

export interface ReportOverview {
  from: string;
  to: string;
  timezone: string;
  newConversations: number;
  resolvedConversations: number;
  previousNewConversations: number;
  previousResolvedConversations: number;
  openByStatus: Record<string, number>;
}

export interface ReportVolumeDay {
  date: string;
  newConversations: number;
  resolvedConversations: number;
  newByChannel: Record<string, number>;
  resolvedByChannel: Record<string, number>;
}

export interface ReportVolume {
  timezone: string;
  days: ReportVolumeDay[];
}

export interface ReportAutomation {
  newConversations: number;
  handedOff: number;
  botResolved: number;
  handoffRate: number | null;
  botResolutionRate: number | null;
  handoffReasons: Record<string, number>;
}

export interface ReportDurationStat {
  medianSeconds: number | null;
  p90Seconds: number | null;
  sampleSize: number;
}

export interface ReportResponseTimes {
  waitForAssignment: ReportDurationStat;
  firstResponse: ReportDurationStat;
  resolution: ReportDurationStat;
  resolvedConversations: number;
  reopenedConversations: number;
  reopenRate: number | null;
}

export interface ReportAgentPerformance {
  agentId: string;
  name: string | null;
  email: string | null;
  avatarUrl: string | null;
  assigned: number;
  resolved: number;
  transferredAway: number;
  medianFirstResponseSeconds: number | null;
  firstResponseSampleSize: number;
}

export interface ReportBusyHours {
  timezone: string;
  newConversationsByWeekdayAndHour: number[][];
}

function toParams(query: ReportQuery): URLSearchParams {
  const params = new URLSearchParams({ from: query.from, to: query.to, tz: query.tz });
  if (query.inboxId) params.append("inboxId", query.inboxId);
  if (query.channelType) params.append("channelType", query.channelType);
  if (query.agentId) params.append("agentId", query.agentId);
  return params;
}

class ReportService {
  private async get<T>(path: string, query: ReportQuery): Promise<T> {
    const res = await apiClient.get<ApiResponse<T>>(`/reports/${path}?${toParams(query).toString()}`);
    return res.data.data;
  }

  getOverview(query: ReportQuery): Promise<ReportOverview> {
    return this.get("overview", query);
  }

  getVolume(query: ReportQuery): Promise<ReportVolume> {
    return this.get("volume", query);
  }

  getAutomation(query: ReportQuery): Promise<ReportAutomation> {
    return this.get("automation", query);
  }

  getResponseTimes(query: ReportQuery): Promise<ReportResponseTimes> {
    return this.get("response-times", query);
  }

  async getMyPerformance(query: ReportQuery): Promise<ReportAgentPerformance> {
    const res = await apiClient.get<ApiResponse<ReportAgentPerformance>>(
      `/conversations/me/performance?${toParams(query).toString()}`
    );
    return res.data.data;
  }

  async getAgents(query: ReportQuery): Promise<ReportAgentPerformance[]> {
    const rows = await this.get<ReportAgentPerformance[]>("agents", query);
    return Array.isArray(rows) ? rows : [];
  }

  getBusyHours(query: ReportQuery): Promise<ReportBusyHours> {
    return this.get("busy-hours", query);
  }

  async downloadCsv(report: "agents" | "volume", query: ReportQuery): Promise<Blob> {
    const res = await apiClient.get(`/reports/${report}.csv?${toParams(query).toString()}`, {
      responseType: "blob",
    });
    return res.data;
  }
}

export const reportService = new ReportService();
