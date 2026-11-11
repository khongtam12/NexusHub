import { apiClient } from "./api";

interface AdminApiResponse<T> {
  status: number;
  message: string;
  data: T;
}

export type AnnouncementLevel = "INFO" | "WARNING" | "CRITICAL";

export interface AnnouncementItem {
  id: string;
  title: string;
  content: string;
  level: AnnouncementLevel;
  active: boolean;
  startsAt?: string;
  endsAt?: string;
  createdBy?: string;
  createdAt: string;
  updatedAt?: string;
}

export interface UpsertAnnouncementRequest {
  id?: string;
  title: string;
  content: string;
  level: AnnouncementLevel;
  active: boolean;
  startsAt?: string;
  endsAt?: string;
  reason?: string;
}

export const adminAnnouncementService = {
  async getAll(): Promise<AnnouncementItem[]> {
    const res = await apiClient.get<AdminApiResponse<AnnouncementItem[]>>(
      "/admin/announcements"
    );
    return res.data.data;
  },

  async getActive(): Promise<AnnouncementItem[]> {
    const res = await apiClient.get<AdminApiResponse<AnnouncementItem[]>>(
      "/auth/announcements/active"
    );
    return res.data.data;
  },

  async upsert(data: UpsertAnnouncementRequest): Promise<AnnouncementItem> {
    const res = await apiClient.post<AdminApiResponse<AnnouncementItem>>(
      "/admin/announcements",
      data
    );
    return res.data.data;
  },

  async toggleActive(id: string): Promise<AnnouncementItem> {
    const res = await apiClient.patch<AdminApiResponse<AnnouncementItem>>(
      `/admin/announcements/${id}/toggle`
    );
    return res.data.data;
  },

  async delete(id: string, reason?: string): Promise<void> {
    await apiClient.delete(`/admin/announcements/${id}`, {
      params: { reason },
    });
  },
};
