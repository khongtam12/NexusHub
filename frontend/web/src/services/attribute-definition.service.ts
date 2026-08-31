import { apiClient } from "./api";

export type TaxonomyEntityType = "CONTACT" | "COMPANY";
export type AttributeDataType = "STRING" | "NUMBER" | "BOOLEAN" | "DATE";

export interface AttributeDefinitionResponse {
  id: string;
  tenantId: string;
  entityType: string;
  key: string;
  label: string;
  dataType: AttributeDataType;
  optionsJson?: string;
  createdAt: string;
  updatedAt: string;
  archivedAt?: string | null;
}

export interface CreateAttributeDefinitionRequest {
  entityType: TaxonomyEntityType;
  key: string;
  label: string;
  dataType: AttributeDataType;
}

export interface UpdateAttributeDefinitionRequest {
  label: string;
}

class AttributeDefinitionService {
  async listAttributeDefinitions(entityType: TaxonomyEntityType): Promise<AttributeDefinitionResponse[]> {
    const response = await apiClient.get<AttributeDefinitionResponse[]>(
      `/attribute-definitions?entityType=${entityType}`
    );
    return response.data || [];
  }

  async createAttributeDefinition(payload: CreateAttributeDefinitionRequest): Promise<AttributeDefinitionResponse> {
    const response = await apiClient.post<AttributeDefinitionResponse>("/attribute-definitions", payload);
    return response.data;
  }

  async updateAttributeDefinition(
    id: string,
    payload: UpdateAttributeDefinitionRequest
  ): Promise<AttributeDefinitionResponse> {
    const response = await apiClient.patch<AttributeDefinitionResponse>(`/attribute-definitions/${id}`, payload);
    return response.data;
  }

  async deleteAttributeDefinition(id: string): Promise<void> {
    await apiClient.delete(`/attribute-definitions/${id}`);
  }
}

export const attributeDefinitionService = new AttributeDefinitionService();
