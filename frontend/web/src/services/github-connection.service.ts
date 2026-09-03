import { apiClient } from "./api";

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- luồng
// "Connect GitHub account" (đọc được repo riêng tư), khác connector "public
// repo" của B4 (không cần API này, chỉ dán tay owner/repo trong
// create-source-modal.tsx).

export interface GithubConnectUrlResponse {
  installUrl: string;
}

export interface GithubConnectionResponse {
  connected: boolean;
  connectionId?: string | null;
  githubAccountLogin?: string | null;
  connectedBy?: string | null;
  connectedAt?: string | null;
}

export interface GithubRepoResponse {
  owner: string;
  name: string;
  defaultBranch: string;
  privateRepo: boolean;
}

// Khớp backend/knowledge-service/.../controller/GithubConnectionController.java
class GithubConnectionService {
  // GET .../connect -- trả URL cài đặt GitHub App kèm state đã ký (chống
  // CSRF, xem GithubOAuthStateService). Gọi ngay TRƯỚC KHI redirect, không
  // cache lại -- state hết hạn sau 10 phút.
  async getConnectUrl(): Promise<GithubConnectUrlResponse> {
    const response = await apiClient.get<GithubConnectUrlResponse>("/knowledge/github/connect");
    return response.data;
  }

  // Trang callback (app/dashboard/knowledge/github/callback) gọi hàm này
  // với installation_id + state đọc từ query string GitHub redirect về.
  async completeCallback(installationId: string, state: string): Promise<GithubConnectionResponse> {
    const response = await apiClient.post<GithubConnectionResponse>("/knowledge/github/callback", {
      installationId,
      state,
    });
    return response.data;
  }

  async getConnection(): Promise<GithubConnectionResponse> {
    const response = await apiClient.get<GithubConnectionResponse>("/knowledge/github/connection");
    return response.data;
  }

  // D9 -- disconnect KHÔNG xoá source/content đã sync trước đó, chỉ ngắt
  // kết nối. Backend tự xử lý phần đó.
  async disconnect(): Promise<void> {
    await apiClient.delete("/knowledge/github/connection");
  }

  // D8 -- đúng danh sách repo App ĐÃ được cấp quyền, không phải toàn bộ tài khoản.
  async listRepos(): Promise<GithubRepoResponse[]> {
    const response = await apiClient.get<GithubRepoResponse[]>("/knowledge/github/repos");
    return response.data || [];
  }
}

export const githubConnectionService = new GithubConnectionService();
