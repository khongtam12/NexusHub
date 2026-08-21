import axios, {
  type AxiosError,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from "axios";
import { useAuthStore } from "@/stores/auth-store";

// ─── ApiResponse Wrapper ───
export interface ApiResponse<T> {
  code?: number;
  message?: string;
  data: T;
}

// ─── ApiError: Giữ backward-compatible với codebase hiện tại ───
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

// ─── Trích xuất message từ backend response ───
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

function getApiBaseURL(): string {
  if (typeof window !== "undefined") {
    const protocol = window.location.protocol === "https:" ? "https:" : "http:";
    return `${protocol}//${window.location.hostname}:8080/api/v1`;
  }

  return process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1";
}

// ─── Axios Instance ───
const apiClient = axios.create({
  baseURL: getApiBaseURL(),
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
  },
});

// ─── Request Interceptor: Tự động gắn X-Tenant-Id ───
// Uu tien "activeWorkspaceId" (localStorage, ghi DONG BO ngay luc bam doi
// workspace) truoc "lastActiveTenantId" (Zustand store, chi cap nhat SAU KHI
// authService.updateActiveTenant() - 2 network round-trip - resolve). Handler
// doi workspace o dashboard-sidebar.tsx khong await lenh goi do, nen neu uu
// tien lastActiveTenantId se co khoang trong vai tram ms (hoac mai mai neu
// request loi) ma header gui tenant CU trong khi UI da hien tenant MOI. Dung
// dung 1 thu tu uu tien nhu useActiveWorkspace() (hooks/use-active-workspace.ts)
// dang dung cho ca app de tranh lech pha.
apiClient.interceptors.request.use((config) => {
  const tenantId =
    (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") : null) ||
    useAuthStore.getState().user?.lastActiveTenantId;
  if (tenantId) {
    config.headers["X-Tenant-Id"] = tenantId;
  }

  // Axios tự động xóa Content-Type khi body là FormData
  // để browser tự gắn multipart/form-data + boundary
  if (config.data instanceof FormData) {
    delete config.headers["Content-Type"];
  }

  return config;
});

// ─── Response Interceptor: Tự động refresh token khi 401 ───

// State cho cơ chế queuing: Chỉ 1 request refresh tại 1 thời điểm
let isRefreshing = false;
let failedQueue: {
  resolve: (value: AxiosResponse | Promise<AxiosResponse>) => void;
  reject: (error: unknown) => void;
  config: InternalAxiosRequestConfig;
}[] = [];

/**
 * Sau khi refresh thành công/thất bại, xử lý tất cả requests đang đợi
 */
function processQueue(error: AxiosError | null) {
  failedQueue.forEach(({ resolve, reject, config }) => {
    if (error) {
      reject(error);
    } else {
      // Retry request ban đầu với cookie mới (cookie tự động gửi bởi browser)
      resolve(apiClient(config));
    }
  });
  failedQueue = [];
}

/**
 * Chuyển hướng về login khi refresh token cũng hết hạn
 */
function handleUnauthorized() {
  if (typeof window === "undefined") return;

  localStorage.removeItem("currentUser");
  localStorage.removeItem("auth-storage");
  useAuthStore.getState().clearUser();

  const currentPath = window.location.pathname;
  const isAuthPage =
    currentPath.startsWith("/login") || currentPath.startsWith("/register");
  if (!isAuthPage) {
    window.location.href = "/login";
  }
}

// Success → pass through
apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as InternalAxiosRequestConfig & {
      _retry?: boolean;
    };

    // Không xử lý nếu: không phải 401, hoặc là auth endpoint, hoặc đã retry
    const isAuthEndpoint =
      originalRequest?.url?.includes("/auth/login") ||
      originalRequest?.url?.includes("/auth/google") ||
      originalRequest?.url?.includes("/auth/refresh");

    if (
      error.response?.status !== 401 ||
      isAuthEndpoint ||
      originalRequest?._retry ||
      typeof window === "undefined"
    ) {
      // Chuyển AxiosError → ApiError cho backward compatibility
      const status = error.response?.status || 500;
      const data = error.response?.data;
      const message = extractMessage(
        data,
        error.message || "Request failed"
      );
      return Promise.reject(new ApiError(status, message, data));
    }

    // Nếu đang có request khác refresh → xếp hàng đợi
    if (isRefreshing) {
      return new Promise<AxiosResponse>((resolve, reject) => {
        failedQueue.push({ resolve, reject, config: originalRequest });
      });
    }

    // Bắt đầu refresh
    isRefreshing = true;
    originalRequest._retry = true;

    try {
      await axios.post(
        `${apiClient.defaults.baseURL}/auth/refresh`,
        {},
        { withCredentials: true }
      );

      // Refresh thành công → xử lý hàng đợi → retry request ban đầu
      processQueue(null);
      return apiClient(originalRequest);
    } catch (refreshError) {
      // Refresh thất bại → reject tất cả request đang đợi → redirect login
      processQueue(refreshError as AxiosError);
      handleUnauthorized();

      const status = (refreshError as AxiosError)?.response?.status || 401;
      return Promise.reject(
        new ApiError(status, "Phiên đăng nhập đã hết hạn")
      );
    } finally {
      isRefreshing = false;
    }
  }
);

export { apiClient };
