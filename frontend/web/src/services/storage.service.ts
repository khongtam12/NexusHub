import { apiClient, type ApiResponse } from "./api";
import { chatUploadMime } from "./chat-upload-policy";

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
  /**
   * Uploads one chat attachment to the private bucket. The server chooses the key and returns an upload
   * token; the message is created later from tokens only, never from a key the browser names.
   */
  async uploadPrivateChatFile(conversationId: string, file: File): Promise<{ key: string; token: string }> {
    const mime = chatUploadMime(file);
    if (!mime) throw new Error("Unsupported file type.");
    const response = await apiClient.post<ApiResponse<ChatUploadGrant>>(
      `/messages/conversation/${encodeURIComponent(conversationId)}/attachment-uploads`,
      { file_name: file.name, mime_type: mime, size_bytes: file.size },
    );
    const { key, uploadUrl, requiredHeaders, upload_token } = response.data.data;
    await putSignedFile(uploadUrl, requiredHeaders, mime, file);
    return { key, token: upload_token };
  }

  /**
   * Uploads a file an agent attaches to an email reply (`reply`) or an email template (`template`) to the
   * private bucket. Only the key is kept; the file is read back through a short-lived signed link.
   */
  async uploadPrivateEmailFile(file: File, purpose: "reply" | "template"): Promise<{ key: string; mimeType: string }> {
    const mime = chatUploadMime(file);
    if (!mime) throw new Error(`"${file.name}" is not a supported file type.`);
    const response = await apiClient.post<PrivateUploadGrant>("/storage/email-uploads", {
      purpose, fileName: file.name, contentType: mime, size: file.size,
    });
    const { key, uploadUrl, requiredHeaders } = response.data;
    await putSignedFile(uploadUrl, requiredHeaders, mime, file);
    return { key, mimeType: mime };
  }

  /** Short-lived links for the workspace's private email template files, by key. */
  async getEmailTemplateFileLinks(keys: string[]): Promise<Record<string, { url: string; expiresAt: string }>> {
    const response = await apiClient.post<Record<string, { url: string; expiresAt: string }>>(
      "/storage/email-templates/read-urls", { keys },
    );
    return response.data ?? {};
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

type PrivateUploadGrant = {
  key: string;
  uploadUrl: string;
  requiredHeaders: Record<string, string[]>;
};

/** PUTs a file to a presigned URL with its signed headers and no session credentials. */
async function putSignedFile(uploadUrl: string, requiredHeaders: Record<string, string[]>, mime: string, file: File) {
  const headers = new Headers();
  for (const [name, values] of Object.entries(requiredHeaders)) {
    for (const value of values) headers.append(name, value);
  }
  // Keep the signed conditional PUT header. The type must equal the one the URL was signed with, which may
  // differ from what the browser reported.
  headers.set("Content-Type", mime);
  const uploaded = await fetch(uploadUrl, {
    method: "PUT", headers, body: file, credentials: "omit", redirect: "error",
  });
  if (!uploaded.ok) throw new Error("Private file upload failed.");
}

export const storageService = new StorageService();
