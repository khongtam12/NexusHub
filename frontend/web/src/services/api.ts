import axios, {
  type AxiosError,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from "axios";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import { ACCOUNT_SUSPENDED_CODE, type SessionEndReason } from "@/lib/session-notice";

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
  // Nhánh admin (Đ2, docs/admin-frontend-plan.md): X-Tenant-Id vô nghĩa với các request
  // /admin/**, gateway đã cho nhánh này thoát sớm khỏi luồng kiểm tra quyền theo tenant. Bỏ
  // header để không ai đọc code sau này hiểu nhầm là admin bị ràng buộc theo tenant.
  const isAdminRequest = config.url?.startsWith("/admin");

  if (!isAdminRequest) {
    const tenantId =
      (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") : null) ||
      useAuthStore.getState().user?.lastActiveTenantId;
    if (tenantId) {
      config.headers["X-Tenant-Id"] = tenantId;
    }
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

// State cho de-duplication toast
let lastToastTime = 0;
let lastToastMessage = "";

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
 * Chuyển hướng về login khi refresh token cũng hết hạn.
 *
 * Đ1 (docs/admin-frontend-plan.md): admin đang ở nhánh /admin phải về /admin/login, không
 * phải /login của tenant — nếu không, một admin bị văng session sẽ thấy trang đăng nhập sai
 * và mất bối cảnh mình đang ở khu vực nào.
 */
function handleUnauthorized(reason: SessionEndReason = "session-ended") {
  if (typeof window === "undefined") return;

  localStorage.removeItem("currentUser");
  localStorage.removeItem("auth-storage");
  useAuthStore.getState().clearUser();

  const currentPath = window.location.pathname;
  const isAdminArea = currentPath.startsWith("/admin");
  const loginPath = isAdminArea ? "/admin/login" : "/login";
  const isAuthPage =
    currentPath.startsWith("/login") ||
    currentPath.startsWith("/register") ||
    currentPath.startsWith("/admin/login");
  if (!isAuthPage) {
    const currentUrl = window.location.pathname + window.location.search;
    window.location.href = `${loginPath}?redirect=${encodeURIComponent(currentUrl)}&reason=${reason}`;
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

      // Tenant bị khoá/xoá (gateway AuthorizationFilter, chặn thật khi
      // TENANT_LOCK_ENFORCEMENT_MODE=enforce): báo qua sự kiện toàn cục để TenantLockBanner xử
      // lý, KHÔNG toast chung ở đây — tránh báo trùng/sai loại lỗi ("không đủ quyền" và "workspace
      // bị khoá" là hai chuyện khác nhau).
      const isTenantLocked =
        status === 403 && !!data && typeof data === "object" && (data as { error?: unknown }).error === "TENANT_LOCKED";

      if (isTenantLocked && typeof window !== "undefined") {
        window.dispatchEvent(new CustomEvent("tenant-locked", { detail: { message } }));
      }

      // Hiển thị thông báo khi bị chặn phân quyền (403 Forbidden)
      if (status === 403 && !isTenantLocked) {
        if (typeof window !== "undefined" && !window.location.pathname.includes("/accept-invite")) {
          const displayMsg =
            message && message !== "Unauthorized" && !message.includes("Request failed")
              ? message
              : "You do not have permission to access or perform this action!";

          // Chống trùng lặp thông báo trong vòng 1 giây
          const now = Date.now();
          if (now - lastToastTime > 1000 || displayMsg !== lastToastMessage) {
            toast.error(displayMsg);
            lastToastTime = now;
            lastToastMessage = displayMsg;
          }
        }
      }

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

      // Refresh là lúc backend biết chắc lý do (tài khoản bị khoá) và có thể báo cho chủ
      // tài khoản; các lý do khác (hết hạn, bị buộc đăng xuất) chỉ là "phiên đã kết thúc".
      const refreshBody = (refreshError as AxiosError)?.response?.data as { status?: number } | undefined;
      handleUnauthorized(
        refreshBody?.status === ACCOUNT_SUSPENDED_CODE ? "account-suspended" : "session-ended"
      );

      const status = (refreshError as AxiosError)?.response?.status || 401;
      return Promise.reject(
        new ApiError(status, "Your session has expired")
      );
    } finally {
      isRefreshing = false;
    }
  }
);

export { apiClient };
