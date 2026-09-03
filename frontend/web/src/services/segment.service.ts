import { apiClient } from "./api";
import type { PageResponse } from "./contact.service";

export type SegmentEntityType = "CONTACT" | "COMPANY";
export type SegmentGroupOperator = "AND" | "OR";
export type SegmentLeafType = "FIELD" | "ATTRIBUTE" | "TAG";
export type SegmentComparator =
  | "EQUALS"
  | "NOT_EQUALS"
  | "CONTAINS"
  | "GREATER_THAN"
  | "LESS_THAN"
  | "IS_SET"
  | "IS_NOT_SET";

/**
 * Cay dieu kien AND/OR de quy - node nhom khi co operator+conditions, node
 * la khi co type (FIELD/ATTRIBUTE/TAG). Khop dung SegmentRule.java ben
 * contact-service (Giai doan 3).
 */
export interface SegmentRule {
  operator?: SegmentGroupOperator;
  conditions?: SegmentRule[];
  type?: SegmentLeafType;
  field?: string;
  key?: string;
  tagId?: string;
  comparator?: SegmentComparator;
  value?: string | number | boolean | null;
}

export interface SegmentResponse {
  id: string;
  tenantId: string;
  name: string;
  entityType: SegmentEntityType;
  rule: SegmentRule;
  createdAt: string;
  updatedAt: string;
}

export interface CreateSegmentRequest {
  name: string;
  entityType: SegmentEntityType;
  rule: SegmentRule;
}

export interface UpdateSegmentRequest {
  name?: string;
  rule?: SegmentRule;
}

export interface PreviewSegmentRequest {
  entityType: SegmentEntityType;
  rule: SegmentRule;
}

export interface SegmentResultsParams {
  page?: number;
  size?: number;
}

class SegmentService {
  async listSegments(entityType: SegmentEntityType): Promise<SegmentResponse[]> {
    const response = await apiClient.get<SegmentResponse[]>(`/segments?entityType=${entityType}`);
    return response.data || [];
  }

  async getSegmentById(id: string): Promise<SegmentResponse> {
    const response = await apiClient.get<SegmentResponse>(`/segments/${id}`);
    return response.data;
  }

  async createSegment(payload: CreateSegmentRequest): Promise<SegmentResponse> {
    const response = await apiClient.post<SegmentResponse>("/segments", payload);
    return response.data;
  }

  async updateSegment(id: string, payload: UpdateSegmentRequest): Promise<SegmentResponse> {
    const response = await apiClient.patch<SegmentResponse>(`/segments/${id}`, payload);
    return response.data;
  }

  async deleteSegment(id: string): Promise<void> {
    await apiClient.delete(`/segments/${id}`);
  }

  /** Dung de canh bao truoc khi ngung dung (archive) 1 attribute definition. */
  async findReferencingAttribute(entityType: SegmentEntityType, attributeKey: string): Promise<SegmentResponse[]> {
    const response = await apiClient.get<SegmentResponse[]>(
      `/segments/attribute-references?entityType=${entityType}&attributeKey=${encodeURIComponent(attributeKey)}`
    );
    return response.data || [];
  }

  /** T la ContactResponse hoac CompanyResponse tuy segment.entityType - caller tu chon type. */
  async getResults<T>(id: string, params: SegmentResultsParams = {}): Promise<PageResponse<T>> {
    const query = new URLSearchParams();
    if (params.page !== undefined) query.append("page", String(params.page));
    if (params.size !== undefined) query.append("size", String(params.size));

    const response = await apiClient.get<PageResponse<T>>(`/segments/${id}/results?${query.toString()}`);
    return response.data;
  }

  async getCount(id: string): Promise<number> {
    const response = await apiClient.get<{ count: number }>(`/segments/${id}/count`);
    return response.data.count;
  }

  async previewRule<T>(payload: PreviewSegmentRequest, params: SegmentResultsParams = {}): Promise<PageResponse<T>> {
    const query = new URLSearchParams();
    if (params.page !== undefined) query.append("page", String(params.page));
    if (params.size !== undefined) query.append("size", String(params.size));

    const response = await apiClient.post<PageResponse<T>>(`/segments/preview?${query.toString()}`, payload);
    return response.data;
  }
}

export const segmentService = new SegmentService();
