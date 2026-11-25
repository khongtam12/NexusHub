import { apiClient } from "./api";

export type IntegrationKind = "OPENAPI" | "MCP";
export type IntegrationAuthType = "NONE" | "BEARER" | "API_KEY_HEADER";
export type IntegrationHealthStatus = "UNKNOWN" | "HEALTHY" | "UNHEALTHY";
export type ToolIdentityPolicy = "VERIFIED_CUSTOMER" | "PUBLIC_READ";

export interface TenantIntegration {
  id: string;
  tenant_id: string;
  kind: IntegrationKind;
  name: string;
  base_url: string;
  spec_url: string | null;
  mcp_endpoint: string | null;
  auth_type: IntegrationAuthType;
  auth_header_name: string;
  has_secret: boolean;
  secret_hint: string | null;
  secret_updated_at: string | null;
  timeout_ms: number;
  enabled: boolean;
  health_status: IntegrationHealthStatus;
  discovered_tool_count: number;
  active_tool_count?: number;
  last_synced_at: string | null;
  last_tested_at: string | null;
  last_error_code: string | null;
  created_at: string;
  updated_at: string;
}

export interface TenantTool {
  id: string;
  tenant_id: string;
  integration_id: string;
  source_kind: IntegrationKind;
  code: string;
  name: string;
  description: string;
  routing_examples: string[];
  identity_policy: ToolIdentityPolicy;
  identity_param_name: string | null;
  allowed_channels: string[];
  router_param_schema: {
    type?: string;
    properties?: Record<string, { type?: string; description?: string; enum?: string[] }>;
    required?: string[];
  };
  read_only_verified?: boolean;
  enabled: boolean;
  created_at: string;
  updated_at: string;
}

export interface SkippedToolNotice {
  name: string;
  reason: string;
}

export interface DiscoverySummaryResponse {
  integration: TenantIntegration;
  tools: TenantTool[];
  skipped: SkippedToolNotice[];
}

export interface PaginatedToolsResponse {
  items: TenantTool[];
  total: number;
  page: number;
  page_size: number;
  total_all: number;
  active_count: number;
}

export interface ListToolsParams {
  integration_id?: string;
  enabled?: boolean;
  search?: string;
  page?: number;
  page_size?: number;
}

export interface TestIntegrationResponse {
  ok: boolean;
  elapsed_ms: number;
  discovered_count: number;
  skipped_count: number;
  integration: TenantIntegration;
}

export interface TestToolResponse {
  ok: boolean;
  status_code: number;
  elapsed_ms: number;
  ownership_verified: boolean;
  formatted_reply: string;
  raw_preview?: unknown;
  error_code?: string | null;
}

export interface CreateIntegrationPayload {
  kind: IntegrationKind;
  name: string;
  base_url?: string;
  spec_url?: string | null;
  inline_spec?: string | null;
  mcp_endpoint?: string | null;
  auth_type: IntegrationAuthType;
  auth_header_name?: string;
  secret_value?: string | null;
  timeout_ms?: number;
}

export interface UpdateIntegrationPayload {
  name: string;
  base_url?: string;
  spec_url?: string | null;
  mcp_endpoint?: string | null;
  auth_type: IntegrationAuthType;
  auth_header_name?: string;
  secret_value?: string | null;
  timeout_ms?: number;
}

export const integrationService = {
  async listIntegrations(): Promise<TenantIntegration[]> {
    return (await apiClient.get<TenantIntegration[]>("/fin-ai/integrations")).data;
  },

  async createIntegration(payload: CreateIntegrationPayload): Promise<DiscoverySummaryResponse> {
    return (await apiClient.post<DiscoverySummaryResponse>("/fin-ai/integrations", payload)).data;
  },

  async updateIntegration(id: string, payload: UpdateIntegrationPayload): Promise<TenantIntegration> {
    return (await apiClient.put<TenantIntegration>(`/fin-ai/integrations/${id}`, payload)).data;
  },

  async toggleIntegration(id: string, enabled: boolean): Promise<TenantIntegration> {
    return (await apiClient.patch<TenantIntegration>(`/fin-ai/integrations/${id}/toggle`, { enabled })).data;
  },

  async deleteIntegration(id: string): Promise<void> {
    await apiClient.delete(`/fin-ai/integrations/${id}`);
  },

  async testIntegration(id: string): Promise<TestIntegrationResponse> {
    return (await apiClient.post<TestIntegrationResponse>(`/fin-ai/integrations/${id}/test`)).data;
  },

  async syncIntegration(id: string, inlineSpec?: string): Promise<DiscoverySummaryResponse> {
    return (
      await apiClient.post<DiscoverySummaryResponse>(`/fin-ai/integrations/${id}/sync`, {
        inline_spec: inlineSpec || null,
      })
    ).data;
  },

  async listTools(params?: ListToolsParams): Promise<PaginatedToolsResponse> {
    const query: Record<string, string | number | boolean> = {};
    if (params?.integration_id) query.integration_id = params.integration_id;
    if (typeof params?.enabled === "boolean") query.enabled = params.enabled;
    if (params?.search && params.search.trim()) query.search = params.search.trim();
    if (params?.page) query.page = params.page;
    if (params?.page_size) query.page_size = params.page_size;
    return (
      await apiClient.get<PaginatedToolsResponse>("/fin-ai/integrations/tools", {
        params: query,
      })
    ).data;
  },

  async toggleTool(toolId: string, enabled: boolean): Promise<TenantTool> {
    return (
      await apiClient.patch<TenantTool>(`/fin-ai/integrations/tools/${toolId}/toggle`, { enabled })
    ).data;
  },

  async updateTool(
    toolId: string,
    payload: { description?: string; routing_examples?: string[]; allowed_channels?: string[] },
  ): Promise<TenantTool> {
    return (await apiClient.patch<TenantTool>(`/fin-ai/integrations/tools/${toolId}`, payload)).data;
  },

  async testTool(
    toolId: string,
    payload: { params: Record<string, unknown>; test_customer_ref?: string | null },
  ): Promise<TestToolResponse> {
    return (await apiClient.post<TestToolResponse>(`/fin-ai/integrations/tools/${toolId}/test`, payload)).data;
  },
};
