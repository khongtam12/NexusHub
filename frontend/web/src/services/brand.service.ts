import { apiClient } from "./api";

export interface BrandResponse {
  id: string;
  name: string;
  logoUrl?: string | null;
  isDefault: boolean;
  archived: boolean;
  createdAt?: string;
}

export interface BrandPayload {
  name: string;
  logoUrl?: string | null;
}

class BrandService {
  async listBrands(includeArchived = false): Promise<BrandResponse[]> {
    const response = await apiClient.get<BrandResponse[]>("/brands", { params: { includeArchived } });
    return response.data || [];
  }

  async createBrand(payload: BrandPayload): Promise<BrandResponse> {
    const response = await apiClient.post<BrandResponse>("/brands", payload);
    return response.data;
  }

  async updateBrand(id: string, payload: BrandPayload): Promise<BrandResponse> {
    const response = await apiClient.patch<BrandResponse>(`/brands/${id}`, payload);
    return response.data;
  }

  async setDefaultBrand(id: string): Promise<BrandResponse> {
    const response = await apiClient.put<BrandResponse>(`/brands/${id}/default`);
    return response.data;
  }

  async archiveBrand(id: string): Promise<BrandResponse> {
    const response = await apiClient.put<BrandResponse>(`/brands/${id}/archive`);
    return response.data;
  }

  async unarchiveBrand(id: string): Promise<BrandResponse> {
    const response = await apiClient.put<BrandResponse>(`/brands/${id}/unarchive`);
    return response.data;
  }
}

export const brandService = new BrandService();
