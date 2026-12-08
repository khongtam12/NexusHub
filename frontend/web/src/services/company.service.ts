import { apiClient } from "./api";
import type { AttributeValue, PageResponse } from "./contact.service";
import type { TagResponse } from "./tag.service";

export interface CompanyResponse {
  id: string;
  tenantId: string;
  name: string;
  website?: string;
  industry?: string;
  size?: number;
  customAttributes?: Record<string, AttributeValue>;
  createdAt: string;
  updatedAt: string;
  tags?: TagResponse[];
  contactCount?: number;
}

export interface CreateCompanyRequest {
  name: string;
  website?: string;
  industry?: string;
  size?: number;
}

export interface UpdateCompanyRequest {
  name?: string;
  website?: string;
  industry?: string;
  size?: number;
}

export interface ListCompaniesParams {
  q?: string;
  /** Companies created within the last N days (server clock). */
  createdWithinDays?: number;
  page?: number;
  size?: number;
}

class CompanyService {
  async listCompanies(params: ListCompaniesParams = {}): Promise<PageResponse<CompanyResponse>> {
    const query = new URLSearchParams();
    if (params.q) query.append("q", params.q);
    if (params.createdWithinDays !== undefined) query.append("createdWithinDays", String(params.createdWithinDays));
    if (params.page !== undefined) query.append("page", String(params.page));
    if (params.size !== undefined) query.append("size", String(params.size));

    const response = await apiClient.get<PageResponse<CompanyResponse>>(`/companies?${query.toString()}`);
    return response.data;
  }

  async getCompanyById(id: string): Promise<CompanyResponse> {
    const response = await apiClient.get<CompanyResponse>(`/companies/${id}`);
    return response.data;
  }

  async createCompany(payload: CreateCompanyRequest): Promise<CompanyResponse> {
    const response = await apiClient.post<CompanyResponse>("/companies", payload);
    return response.data;
  }

  async updateCompany(id: string, payload: UpdateCompanyRequest): Promise<CompanyResponse> {
    const response = await apiClient.patch<CompanyResponse>(`/companies/${id}`, payload);
    return response.data;
  }

  async deleteCompany(id: string): Promise<void> {
    await apiClient.delete(`/companies/${id}`);
  }

  async updateAttributes(id: string, attributes: Record<string, AttributeValue>): Promise<CompanyResponse> {
    const response = await apiClient.patch<CompanyResponse>(`/companies/${id}/attributes`, attributes);
    return response.data;
  }

  async assignTag(id: string, tagId: string, createdBy?: string): Promise<TagResponse> {
    const query = createdBy ? `?createdBy=${encodeURIComponent(createdBy)}` : "";
    const response = await apiClient.post<TagResponse>(`/companies/${id}/tags/${tagId}${query}`);
    return response.data;
  }

  async unassignTag(id: string, tagId: string): Promise<void> {
    await apiClient.delete(`/companies/${id}/tags/${tagId}`);
  }

  async listCompanyTags(id: string): Promise<TagResponse[]> {
    const response = await apiClient.get<TagResponse[]>(`/companies/${id}/tags`);
    return response.data || [];
  }
}

export const companyService = new CompanyService();
