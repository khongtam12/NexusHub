import { apiClient } from "./api";

export interface PresignedUploadResponse {
  uploadUrl: string;
  fileUrl: string;
  key: string;
}

export interface UploadResponse {
  id: string;
  url: string;
  fileName: string;
}

export class StorageService {
  async uploadViaPresignedUrl(
    file: File,
    folder = "chat/attachments",
    onProgress?: (percent: number) => void
  ): Promise<UploadResponse> {
    const contentType = file.type || "application/octet-stream";

    const response = await apiClient.get<PresignedUploadResponse>(
      `/storage/presigned-upload?folder=${encodeURIComponent(folder)}&fileName=${encodeURIComponent(file.name)}&contentType=${encodeURIComponent(contentType)}`
    );

    const { uploadUrl, fileUrl, key } = response.data;

    await new Promise<void>((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open("PUT", uploadUrl);
      xhr.setRequestHeader("Content-Type", contentType);
      if (onProgress) {
        xhr.upload.onprogress = (event) => {
          if (event.lengthComputable) onProgress(Math.round((event.loaded / event.total) * 100));
        };
      }
      xhr.onload = () => {
        if (xhr.status >= 200 && xhr.status < 300) resolve();
        else reject(new Error(`Direct S3 upload failed with status: ${xhr.status}`));
      };
      xhr.onerror = () => reject(new Error("Direct S3 upload failed: network error"));
      xhr.onabort = () => reject(new Error("Direct S3 upload aborted"));
      xhr.send(file);
    });

    return {
      id: key,
      url: fileUrl,
      fileName: file.name,
    };
  }
}

export const storageService = new StorageService();
