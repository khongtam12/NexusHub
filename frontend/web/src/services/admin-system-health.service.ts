import { apiClient } from "./api";

interface AdminApiResponse<T> {
  status: number;
  message: string;
  data: T;
}

export interface JvmMetrics {
  heapUsedMb: number;
  heapMaxMb: number;
  availableProcessors: number;
  jvmVersion: string;
}

export interface DatabaseHealthItem {
  name: string;
  status: "UP" | "DOWN" | "DEGRADED";
  latencyMs: number;
  details: string;
  tier?: "CRITICAL" | "IMPORTANT" | "SUPPORTING";
}

export interface ServiceHealthItem {
  name: string;
  host: string;
  port: number;
  status: "UP" | "DOWN" | "DEGRADED";
  latencyMs: number;
  tier?: "CRITICAL" | "IMPORTANT" | "SUPPORTING";
}

export interface SystemHealthResponse {
  status: "HEALTHY" | "DEGRADED" | "DOWN";
  timestamp: string;
  uptimeSeconds: number;
  jvm: JvmMetrics;
  databases: DatabaseHealthItem[];
  services: ServiceHealthItem[];
}

export const adminSystemHealthService = {
  async getSystemHealth(): Promise<SystemHealthResponse> {
    const res = await apiClient.get<AdminApiResponse<SystemHealthResponse>>(
      "/admin/system-health"
    );
    return res.data.data;
  },
};
