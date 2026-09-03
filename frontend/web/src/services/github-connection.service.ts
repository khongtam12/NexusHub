import { apiClient } from "./api";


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

class GithubConnectionService {
  async getConnectUrl(): Promise<GithubConnectUrlResponse> {
    const response = await apiClient.get<GithubConnectUrlResponse>("/knowledge/github/connect");
    return response.data;
  }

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

  async disconnect(): Promise<void> {
    await apiClient.delete("/knowledge/github/connection");
  }

  async listRepos(): Promise<GithubRepoResponse[]> {
    const response = await apiClient.get<GithubRepoResponse[]>("/knowledge/github/repos");
    return response.data || [];
  }
}

export const githubConnectionService = new GithubConnectionService();
