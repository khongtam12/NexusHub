import { apiClient } from "./api";

export interface PresignedUrlResponse {
  uploadUrl: string;
  fileUrl: string;
}

export interface UploadResponse {
  id: string;
  url: string;
  fileName: string;
}

export class StorageService {
  async uploadViaPresignedUrl(file: File): Promise<UploadResponse> {
    const timestamp = Date.now();
    const cleanFileName = file.name.replace(/[^a-zA-Z0-9.-]/g, "_");
    const key = `chat/attachments/${timestamp}_${cleanFileName}`;
    const contentType = file.type || "application/octet-stream";

    const response = await apiClient.get<PresignedUrlResponse>(
      `/storage/presigned-url?key=${encodeURIComponent(key)}&contentType=${encodeURIComponent(contentType)}`
    );

    const { uploadUrl, fileUrl } = response.data;

    const s3UploadRes = await fetch(uploadUrl, {
      method: "PUT",
      headers: {
        "Content-Type": contentType,
      },
      body: file,
    });

    if (!s3UploadRes.ok) {
      throw new Error(`Direct S3 upload failed with status: ${s3UploadRes.status}`);
    }

    return {
      id: key,
      url: fileUrl,
      fileName: file.name,
    };
  }

  async uploadFile(file: File, onProgress?: (percent: number) => void, folder?: string): Promise<UploadResponse> {
    const formData = new FormData();
    formData.append("file", file);

    const query = folder ? `?folder=${encodeURIComponent(folder)}` : "";
    const response = await apiClient.post<{ status: number; message: string; data: UploadResponse }>(
      `/storage/upload${query}`,
      formData,
      {
        onUploadProgress: onProgress
          ? (event) => {
              if (event.total) onProgress(Math.round((event.loaded / event.total) * 100));
            }
          : undefined,
      }
    );
    return response.data.data;
  }
}

export const storageService = new StorageService();
