import axios, {
  type AxiosError,
  type AxiosRequestConfig,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from "axios";
import { useAuthStore } from "@/stores/auth-store";
import { toast } from "@/components/ui/toast";
import {
  ACCOUNT_SUSPENDED_CODE,
  markSessionEnded,
  type SessionEndReason,
} from "@/lib/session-notice";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";

export type NexusRequestConfig = AxiosRequestConfig & {
  suppressPlanUpgrade?: boolean;
};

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
  code: string;
  traceId: string | null;
  retryAfterSeconds: number | null;

  constructor(
    status: number,
    message: string,
    data?: unknown,
    code = "REQUEST_FAILED",
    traceId: string | null = null,
    retryAfterSeconds: number | null = null,
  ) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.data = data;
    this.code = code;
    this.traceId = traceId;
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

function readRetryAfterSeconds(value: unknown): number | null {
  if (typeof value !== "string" && typeof value !== "number") return null;
  const raw = String(value).trim();
  if (!/^\d+$/.test(raw)) return null;
  const seconds = Number(raw);
  return Number.isSafeInteger(seconds) && seconds > 0 ? seconds : null;
}

function readErrorMetadata(data: unknown): {
  code: string;
  traceId: string | null;
} {
  if (!data || typeof data !== "object") {
    return { code: "REQUEST_FAILED", traceId: null };
  }
  const body = data as { code?: unknown; error?: unknown; traceId?: unknown };
  const code =
    typeof body.code === "string"
      ? body.code
      : typeof body.error === "string"
        ? body.error
        : "REQUEST_FAILED";
  return {
    code,
    traceId: typeof body.traceId === "string" ? body.traceId : null,
  };
}

const TECHNICAL_ERROR_PATTERNS = [
  /\b(?:SQLSTATE|JDBC|Hibernate|PSQLException|DataIntegrityViolationException)\b/i,
  /\b(?:SELECT|INSERT\s+INTO|UPDATE\s+\S+\s+SET|DELETE\s+FROM)\b/i,
  /\b(?:duplicate key|constraint\s+["']|relation\s+["']?.+does not exist)\b/i,
  /\b(?:java\.|org\.springframework|pymongo|MongoServer|AutoReconnect)\b/i,
  /Traceback \(most recent call last\)|Caused by:|stack trace/i,
  /\bat\s+[\w.$]+\([^)]*\.(?:java|kt):\d+\)/i,
  /\b(?:node_modules|ECONNREFUSED|SSL handshake failed|Zone Allocation failed)\b/i,
  /An unexpected error occurred|Request failed with status code \d+|Network Error|\bReference:\s*[0-9a-f-]{8,}/i,
];

export function sanitizeApiMessage(
  message: string,
  code = "REQUEST_FAILED",
  status?: number,
): string {
  const technical =
    code === "INTERNAL_ERROR" ||
    (status !== undefined && status >= 500) ||
    TECHNICAL_ERROR_PATTERNS.some((pattern) => pattern.test(message));
  if (!technical) return message;
  return "The system is experiencing a temporary issue. Please try again in a few minutes.";
}

// ─── Trích xuất message thô từ backend response ───
function extractRawMessage(data: unknown, fallback: string): string {
  if (typeof data === "string") {
    return data || fallback;
  }

  if (data && typeof data === "object" && "detail" in data) {
    const detail = (data as { detail?: unknown }).detail;
    if (typeof detail === "string" && detail.trim()) {
      return detail;
    }
  }

  if (data && typeof data === "object" && "message" in data) {
    const message = (data as { message?: unknown }).message;
    if (typeof message === "string" && message.trim()) {
      return message;
    }
  }

  return fallback;
}

// ─── Ánh xạ mã lỗi kỹ thuật từ Backend sang thông báo thân thiện cho người dùng ───
function humanizeApiMessage(rawMessage: string): string {
  const trimmed = rawMessage.trim();
  const upper = trimmed.toUpperCase();

  if (upper.startsWith("STORAGE_METADATA_UNAVAILABLE")) {
    return "Unable to verify the uploaded file size from storage right now. Please try again.";
  }
  if (upper.startsWith("STORAGE_METADATA_INVALID")) {
    return "The uploaded file metadata is invalid. Please re-upload the file and try again.";
  }
  if (upper.startsWith("PLAN_QUOTA_EXCEEDED")) {
    if (upper.includes("MAX_KB_SIZE_MB")) {
      return "Knowledge storage limit reached for your current plan. Please upgrade your plan or remove unused sources.";
    }
    return "You have reached the resource limit included in your current plan.";
  }
  if (upper.startsWith("PLAN_UPGRADE_REQUIRED")) {
    return "This feature is not included in your current plan. Upgrade your plan to unlock it.";
  }
  if (upper.startsWith("PLAN_ENTITLEMENTS_UNAVAILABLE")) {
    return "Unable to verify your workspace plan limits at the moment. Please try again shortly.";
  }
  if (upper.startsWith("KNOWLEDGE_QUOTA_VALUE_INVALID")) {
    return "Could not calculate storage quota usage for this file.";
  }

  // Nếu chuỗi có dạng "TECHNICAL_ERROR_CODE: Nội dung thông báo", loại bỏ tiền tố mã lỗi kỹ thuật
  const codePrefixMatch = trimmed.match(/^[A-Z][A-Z0-9_]{3,}:\s*(.+)$/);
  const baseMessage = codePrefixMatch?.[1] ?? trimmed;

  // Loại bỏ các thẻ metadata kỹ thuật như [entitlement=...] hoặc [plan=..., entitlement=...]
  // và đổi tên mã quota kỹ thuật sang tên dễ hiểu cho người dùng
  return baseMessage
    .replace(/\s*\[(?:plan|entitlement)=[^\]]+\]/gi, "")
    .replace(/\bMAX_KB_SIZE_MB\b/g, "Knowledge storage")
    .replace(/\bMAX_AGENTS\b/g, "Active teammates")
    .replace(/\bMAX_CHANNELS\b/g, "Connected channels")
    .replace(/\bMAX_TEAM_INBOXES\b/g, "Team inboxes")
    .replace(/\bMAX_BRANDS\b/g, "Brands")
    .trim();
}

function planRequirement(data: unknown, message: string): string | null {
  if (data && typeof data === "object") {
    const body = data as {
      code?: unknown;
      error?: unknown;
      featureKey?: unknown;
      status?: unknown;
    };
    if (
      body.code === "AGENT_LIMIT_REACHED" ||
      body.error === "AGENT_LIMIT_REACHED"
    ) {
      return "MAX_AGENTS";
    }
    // Quota exceeded (e.g. OVER_QUOTA or scheduled downgrade cap) or expired/suspended
    // access denials are handled by toast, route guards, and dashboard banners —
    // do not auto-pop the upgrade modal behind active dialogs.
    const normalizedMessage = message.toUpperCase();
    if (
      body.code === "PLAN_QUOTA_EXCEEDED" ||
      body.error === "PLAN_QUOTA_EXCEEDED" ||
      body.code === "SUBSCRIPTION_EXPIRED" ||
      body.error === "SUBSCRIPTION_EXPIRED" ||
      body.code === "SUBSCRIPTION_SUSPENDED" ||
      body.error === "SUBSCRIPTION_SUSPENDED" ||
      normalizedMessage.includes("SUBSCRIPTION_EXPIRED") ||
      normalizedMessage.includes("SUBSCRIPTION_SUSPENDED")
    ) {
      return null;
    }
    const explicitlyPlanBlocked =
      body.code === "PLAN_UPGRADE_REQUIRED" ||
      body.error === "PLAN_UPGRADE_REQUIRED" ||
      body.status === 1082;
    if (explicitlyPlanBlocked && typeof body.featureKey === "string")
      return body.featureKey;
    if (
      !explicitlyPlanBlocked &&
      !normalizedMessage.includes("PLAN_UPGRADE_REQUIRED")
    )
      return null;
  } else if (!message.toUpperCase().includes("PLAN_UPGRADE_REQUIRED")) {
    return null;
  }
  const normalized = message.toUpperCase();
  return (
    normalized.match(/PLAN_UPGRADE_REQUIRED:\s*([A-Z][A-Z0-9_]+)/)?.[1] ??
    normalized.match(/PLAN_QUOTA_EXCEEDED:\s*([A-Z][A-Z0-9_]+)/)?.[1] ??
    normalized.match(/\b(MAX_[A-Z0-9_]+)\b/)?.[1] ??
    "CORE_INBOX"
  );
}

function getApiBaseURL(): string {
  if (process.env.NEXT_PUBLIC_API_URL) {
    return process.env.NEXT_PUBLIC_API_URL;
  }

  if (typeof window !== "undefined") {
    const protocol = window.location.protocol === "https:" ? "https:" : "http:";
    return `${protocol}//${window.location.hostname}:8080/api/v1`;
  }

  return "http://localhost:8080/api/v1";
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
// After a confirmed switch, activeWorkspaceId is written before navigating
// to Home. Prefer it over the cached profile, which is refreshed on page load.
// Keep the same precedence as useActiveWorkspace().
apiClient.interceptors.request.use((config) => {
  const isAdminRequest = config.url?.startsWith("/admin");

  if (!isAdminRequest) {
    const tenantId =
      (typeof window !== "undefined"
        ? localStorage.getItem("activeWorkspaceId")
        : null) || useAuthStore.getState().user?.lastActiveTenantId;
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

// State cho de-duplication toast (chống lặp theo từng nội dung lỗi)
const recentErrorToasts = new Map<string, number>();
const ERROR_TOAST_DEDUP_MS = 3500;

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
let isIntentionalSignOut = false;

export function setIntentionalSignOut(active: boolean) {
  isIntentionalSignOut = active;
}

export function handleUnauthorized(reason: SessionEndReason = "session-ended") {
  if (typeof window === "undefined") return;
  if (isIntentionalSignOut && reason === "session-ended") return;

  const activeSession = useAuthStore.getState().sessionConfirmed;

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
  const isProtectedRoute =
    currentPath.startsWith("/dashboard") ||
    currentPath.startsWith("/workspace") ||
    (isAdminArea && !currentPath.startsWith("/admin/login"));

  if (!isAuthPage && isProtectedRoute) {
    const currentUrl = window.location.pathname + window.location.search;
    const shouldIncludeReason =
      reason === "account-suspended" ||
      (activeSession && markSessionEnded(loginPath));
    const reasonSuffix = shouldIncludeReason ? `&reason=${reason}` : "";
    window.location.href = `${loginPath}?redirect=${encodeURIComponent(currentUrl)}${reasonSuffix}`;
  }
}

// Success → pass through
apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as InternalAxiosRequestConfig & {
      _retry?: boolean;
      suppressPlanUpgrade?: boolean;
    };

    // Không xử lý nếu: không phải 401, hoặc là auth endpoint, hoặc đã retry
    const isAuthEndpoint =
      originalRequest?.url?.includes("/auth/login") ||
      originalRequest?.url?.includes("/auth/google") ||
      originalRequest?.url?.includes("/auth/refresh") ||
      originalRequest?.url?.includes("/auth/logout");

    if (
      error.response?.status !== 401 ||
      isAuthEndpoint ||
      isIntentionalSignOut ||
      originalRequest?._retry ||
      typeof window === "undefined"
    ) {
      // Chuyển AxiosError → ApiError cho backward compatibility
      const status = error.response?.status || 500;
      const data = error.response?.data;
      const rawMessage = extractRawMessage(
        data,
        error.message || "Request failed",
      );
      const metadata = readErrorMetadata(data);
      const message = sanitizeApiMessage(
        humanizeApiMessage(rawMessage),
        metadata.code,
        status,
      );

      const isTenantLocked =
        status === 403 &&
        !!data &&
        typeof data === "object" &&
        ((data as { code?: unknown }).code === "TENANT_LOCKED" ||
          (data as { error?: unknown }).error === "TENANT_LOCKED");
      const blockedPlanRequirement = planRequirement(data, rawMessage);

      if (isTenantLocked && typeof window !== "undefined") {
        window.dispatchEvent(
          new CustomEvent("tenant-locked", { detail: { message } }),
        );
      }

      if (
        blockedPlanRequirement &&
        !originalRequest?.suppressPlanUpgrade &&
        typeof window !== "undefined"
      ) {
        window.dispatchEvent(
          new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
            detail: { requirementKey: blockedPlanRequirement },
          }),
        );
      }

      // Hiển thị thông báo khi bị chặn phân quyền (403 Forbidden)
      if (status === 403 && !isTenantLocked && !blockedPlanRequirement) {
        if (
          typeof window !== "undefined" &&
          !window.location.pathname.includes("/accept-invite")
        ) {
          const isSubscriptionOrQuotaCode =
            metadata.code === "PLAN_QUOTA_EXCEEDED" ||
            metadata.code === "SUBSCRIPTION_EXPIRED" ||
            metadata.code === "SUBSCRIPTION_SUSPENDED";
          if (!isSubscriptionOrQuotaCode) {
            window.dispatchEvent(new CustomEvent("permissions-stale"));
          }
          const displayMsg =
            message &&
            message !== "Unauthorized" &&
            !message.includes("Request failed")
              ? message
              : "You do not have permission to access or perform this action!";

          // Chống trùng lặp thông báo theo từng nội dung trong 3.5 giây (tránh spam khi A → B → A → B xen kẽ)
          const now = Date.now();
          const lastShown = recentErrorToasts.get(displayMsg) ?? 0;
          if (now - lastShown > ERROR_TOAST_DEDUP_MS) {
            toast.error(displayMsg);
            recentErrorToasts.set(displayMsg, now);
          }
        }
      }

      return Promise.reject(
        new ApiError(
          status,
          message,
          data,
          metadata.code,
          metadata.traceId,
          readRetryAfterSeconds(error.response?.headers["retry-after"]),
        ),
      );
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
        { withCredentials: true },
      );

      // Refresh thành công → xử lý hàng đợi → retry request ban đầu
      processQueue(null);
      return apiClient(originalRequest);
    } catch (refreshError) {
      // Refresh thất bại → reject tất cả request đang đợi → redirect login
      processQueue(refreshError as AxiosError);

      const refreshBody = (refreshError as AxiosError)?.response?.data as
        | { status?: number }
        | undefined;
      handleUnauthorized(
        refreshBody?.status === ACCOUNT_SUSPENDED_CODE
          ? "account-suspended"
          : "session-ended",
      );

      const status = (refreshError as AxiosError)?.response?.status || 401;
      return Promise.reject(new ApiError(status, "Your session has expired"));
    } finally {
      isRefreshing = false;
    }
  },
);

export { apiClient };
