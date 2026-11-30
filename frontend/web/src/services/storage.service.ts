import { apiClient, type ApiResponse } from "./api";

interface ChatUploadGrant {
  key: string;
  uploadUrl: string;
  requiredHeaders: Record<string, string[]>;
  upload_token: string;
}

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
  async uploadPrivateMessengerImage(conversationId: string, file: File): Promise<{ key: string; token: string }> {
    const response = await apiClient.post<ApiResponse<ChatUploadGrant>>(
      `/messages/conversation/${encodeURIComponent(conversationId)}/attachment-uploads`,
      { file_name: file.name, mime_type: file.type, size_bytes: file.size },
    );
    const { key, uploadUrl, requiredHeaders, upload_token } = response.data.data;
    const headers = new Headers();
    for (const [name, values] of Object.entries(requiredHeaders)) {
      for (const value of values) headers.append(name, value);
    }
    // Keep the signed conditional PUT header, and use a separate request with no session credentials.
    headers.set("Content-Type", file.type);
    const uploaded = await fetch(uploadUrl, {
      method: "PUT", headers, body: file, credentials: "omit", redirect: "error",
    });
    if (!uploaded.ok) throw new Error("Private image upload failed.");
    return { key, token: upload_token };
  }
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
