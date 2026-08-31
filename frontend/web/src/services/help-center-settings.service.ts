import { apiClient } from "./api";

// Khớp backend/knowledge-service/.../controller/HelpCenterSettingsController.java
// (knowledge-helpcenter-admin-plan-v0.1.md §3.2). Dùng apiClient (có auth,
// tự gắn X-Tenant-Id) -- khác knowledge-public.service.ts vốn cố ý dùng
// axios trần cho route public.
// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D18 -- da bo logoUrl va
// primaryColor: mau dai hero gio la hang so trong help-center-shell.tsx.
export interface HelpCenterSettingsResponse {
  siteName: string;
  tagline?: string | null;
  updatedAt: string | null;
  updatedBy?: string | null;
}

export interface UpdateHelpCenterSettingsRequest {
  siteName?: string;
  tagline?: string;
}

class HelpCenterSettingsService {
  async getSettings(): Promise<HelpCenterSettingsResponse> {
    const response = await apiClient.get<HelpCenterSettingsResponse>("/knowledge/helpcenter/settings");
    return response.data;
  }

  async updateSettings(payload: UpdateHelpCenterSettingsRequest): Promise<HelpCenterSettingsResponse> {
    const response = await apiClient.put<HelpCenterSettingsResponse>("/knowledge/helpcenter/settings", payload);
    return response.data;
  }
}

export const helpCenterSettingsService = new HelpCenterSettingsService();
