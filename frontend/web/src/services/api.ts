import { useAuthStore } from "@/stores/auth-store";

export interface ApiResponse<T = unknown> {
  data: T;
  status: number;
  statusText: string;
}

export class ApiError extends Error {
  status: number;
  data: unknown;

  constructor(status: number, message: string, data?: unknown) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.data = data;
  }
}

function extractMessage(data: unknown, fallback: string): string {
  if (typeof data === "string") {
    return data || fallback;
  }

  if (data && typeof data === "object" && "message" in data) {
    const message = (data as { message?: unknown }).message;
    if (typeof message === "string" && message.trim()) {
      return message;
    }
  }

  return fallback;
}

class ApiClient {
  private baseURL: string;

  constructor() {
    this.baseURL = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1";
  }

  private getHeaders(customHeaders?: HeadersInit): Headers {
    const headers = new Headers(customHeaders);

    if (!headers.has("Content-Type")) {
      headers.set("Content-Type", "application/json");
    }

    if (!headers.has("X-Tenant-Id")) {
      const tenantId = useAuthStore.getState().user?.lastActiveTenantId;
      if (tenantId) {
        headers.set("X-Tenant-Id", tenantId);
      }
    }

    return headers;
  }

  private async request<T = unknown>(
    path: string,
    options: RequestInit = {}
  ): Promise<ApiResponse<T>> {
    const url = path.startsWith("http") ? path : `${this.baseURL}${path}`;

    const requestOptions: RequestInit = {
      ...options,
      headers: this.getHeaders(options.headers),
      credentials: "include",
    };

    try {
      const response = await fetch(url, requestOptions);
      const isJson = response.headers.get("content-type")?.includes("application/json");
      const data: unknown = isJson ? await response.json() : await response.text();

      if (!response.ok) {
        if (response.status === 401 && typeof window !== "undefined") {
          this.handleUnauthorized();
        }

        throw new ApiError(
          response.status,
          extractMessage(data, response.statusText || "Request failed"),
          data
        );
      }

      return {
        data: data as T,
        status: response.status,
        statusText: response.statusText,
      };
    } catch (error) {
      if (error instanceof ApiError) {
        throw error;
      }

      throw new ApiError(
        500,
        error instanceof Error ? error.message : "Network error"
      );
    }
  }

  private handleUnauthorized() {
    if (typeof window === "undefined") return;

    localStorage.removeItem("currentUser");
    localStorage.removeItem("auth-storage");
    useAuthStore.getState().clearUser();

    const currentPath = window.location.pathname;
    const isAuthPage = currentPath.startsWith("/login") || currentPath.startsWith("/register");
    if (!isAuthPage) {
      window.location.href = "/login";
    }
  }

  async get<T = unknown>(path: string, options?: RequestInit): Promise<ApiResponse<T>> {
    return this.request<T>(path, { ...options, method: "GET" });
  }

  async post<T = unknown, B = unknown>(
    path: string,
    body?: B,
    options?: RequestInit
  ): Promise<ApiResponse<T>> {
    return this.request<T>(path, {
      ...options,
      method: "POST",
      body: body ? JSON.stringify(body) : undefined,
    });
  }

  async put<T = unknown, B = unknown>(
    path: string,
    body?: B,
    options?: RequestInit
  ): Promise<ApiResponse<T>> {
    return this.request<T>(path, {
      ...options,
      method: "PUT",
      body: body ? JSON.stringify(body) : undefined,
    });
  }

  async patch<T = unknown, B = unknown>(
    path: string,
    body?: B,
    options?: RequestInit
  ): Promise<ApiResponse<T>> {
    return this.request<T>(path, {
      ...options,
      method: "PATCH",
      body: body ? JSON.stringify(body) : undefined,
    });
  }

  async delete<T = unknown>(path: string, options?: RequestInit): Promise<ApiResponse<T>> {
    return this.request<T>(path, { ...options, method: "DELETE" });
  }
}

export const apiClient = new ApiClient();
