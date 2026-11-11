import { apiClient } from "./api";

export type AnnouncementLevel = "INFO" | "WARNING" | "CRITICAL";

export interface ActiveAnnouncement {
  id: string;
  title: string;
  content: string;
  level: AnnouncementLevel;
  active: boolean;
  startsAt?: string;
  endsAt?: string;
  createdAt: string;
}

interface ApiResponse<T> {
  status: number;
  message: string;
  data: T;
}

export const announcementService = {
  async getActiveAnnouncements(): Promise<ActiveAnnouncement[]> {
    try {
      const res = await apiClient.get<ApiResponse<ActiveAnnouncement[]>>(
        "/auth/announcements/active"
      );
      return res.data.data || [];
    } catch {
      return [];
    }
  },
};
