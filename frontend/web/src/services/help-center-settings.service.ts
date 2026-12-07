import { apiClient } from "./api";

export interface HelpCenterSettingsResponse {
  siteName: string;
  tagline?: string | null;
  logoUrl?: string | null;
  primaryColor?: string | null;
  updatedAt: string | null;
  updatedBy?: string | null;
}

export interface UpdateHelpCenterSettingsRequest {
  siteName?: string;
  tagline?: string;
  /** Empty string removes the logo. */
  logoUrl?: string;
  /** `#rrggbb`. */
  primaryColor?: string;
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
