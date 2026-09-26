import { ConversationAccessScope } from "@/hooks/use-permissions";
import { apiClient, ApiError } from "./api";
import { useAuthStore } from "@/stores/auth-store";

export const MembershipRole = {
  OWNER: "OWNER",
  ADMIN: "ADMIN",
  AGENT: "AGENT",
  MEMBER: "MEMBER",
  CUSTOM: "CUSTOM",
};

export interface User {
  id: string;
  email: string;
  firstName?: string;
  lastName?: string;
  systemRole?: string;
  status?: string;
  name?: string;
  timezone?: string
  avatarUrl?: string;
  lastActiveTenantId?: string;
  agentId?: string;
  appId?: string;
  tenantRole?: string;
  conversationAccess?: ConversationAccessScope;
  permissions?: string[];
  /** Account is linked to Google; used to hide the change-password UI. */
  googleLinked?: boolean;
}

interface LoginBody {
  userId: string;
  authenticated: boolean;
}

interface BackendResponse<T> {
  status: number;
  message: string;
  data: T;
}

type CurrentUserDto = {
  id: string;
  email: string;
  firstName?: string;
  lastName?: string;
  systemRole?: string;
  status?: string;
  timezone?: string
  lastActiveTenantId?: string;
  agentId?: string;
  tenantRole?: string;
  appId?: string;
  conversationAccess?: ConversationAccessScope;
  permissions?: string[];
  googleLinked?: boolean;
};

class AuthService {
  async login(credentials: { email: string; password: string }): Promise<User> {
    const response = await apiClient.post<BackendResponse<LoginBody>>(
      "/auth/login",
      credentials
    );

    const body = response.data;

    if (!body?.data?.authenticated) {
      throw new ApiError(401, body?.message || "Authentication failed");
    }

    const user = await this.getCurrentUser();
    if (user) {
      return user;
    }

    const minimalUser: User = {
      id: body.data.userId,
      email: credentials.email,
    };

    useAuthStore.getState().setUser(minimalUser);
    return minimalUser;
  }

  async loginWithGoogle(idToken: string): Promise<User> {
    const response = await apiClient.post<BackendResponse<LoginBody>>(
      "/auth/google",
      { idToken }
    );

    const body = response.data;

    if (!body?.data?.authenticated) {
      throw new ApiError(401, body?.message || "Google authentication failed");
    }

    const user = await this.getCurrentUser();
    if (!user) {
      throw new ApiError(401, "Không lấy được thông tin người dùng");
    }

    return user;
  }

  async logout(): Promise<void> {
    try {
      await apiClient.post("/auth/logout");
    } catch (error) {
      console.error("Logout request failed:", error);
    } finally {
      this.clearStoredUser();
    }
  }

  /**
   * The server revokes every session on success (and clears the auth cookies), so the caller must
   * send the user to a sign-in page afterwards; local state is cleared here to match.
   */
  async changePassword(payload: { currentPassword: string; newPassword: string }): Promise<void> {
    await apiClient.post("/auth/change-password", payload);
    this.clearStoredUser();
  }

  /**
   * The server answers identically whether or not the email has an account, so a successful call
   * says nothing about whether a code was actually sent.
   */
  async requestPasswordReset(email: string): Promise<void> {
    await apiClient.post("/auth/forgot-password", { email });
  }

  /**
   * The server revokes every session on success and does not sign the user in, so the caller must
   * send the user to the sign-in page afterwards.
   */
  async resetPassword(payload: { email: string; otpCode: string; newPassword: string }): Promise<void> {
    await apiClient.post("/auth/reset-password", payload);
    this.clearStoredUser();
  }

  async getCurrentUser(): Promise<User | null> {
    if (typeof window === "undefined") return null;

    try {
      const response = await apiClient.get<BackendResponse<CurrentUserDto>>(
        "/auth/me"
      );

      const dto = response.data?.data;
      if (!dto) return null;
      console.log("user", dto)

      const user: User = {
        id: dto.id,
        email: dto.email,
        firstName: dto.firstName,
        lastName: dto.lastName,
        systemRole: dto.systemRole,
        status: dto.status,
        timezone: dto.timezone,
        name: [dto.firstName, dto.lastName].filter(Boolean).join(" ") || dto.email,
        lastActiveTenantId: dto.lastActiveTenantId,
        agentId: dto.agentId || dto.id,
        tenantRole: dto.tenantRole,
        appId: dto.appId,
        conversationAccess: dto.conversationAccess,
        permissions: dto.permissions || [],
        googleLinked: dto.googleLinked ?? false,
      };

      useAuthStore.getState().setUser(user);
      return user;
    } catch (error) {
      if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
        return null;
      }

      return useAuthStore.getState().user;
    }
  }

  async updateActiveTenant(tenantId: string): Promise<void> {
    try {
      await apiClient.put("/auth/active-tenant", { tenantId });
      // Re-fetch user profile for new tenant to update agentId
      await this.getCurrentUser();
    } catch (error) {
      console.error("Failed to update active tenant on server:", error);
    }
  }

  isAuthenticated(): boolean {
    if (typeof window === "undefined") return false;
    return useAuthStore.getState().isAuthenticated;
  }

  getCachedUser(): User | null {
    if (typeof window === "undefined") return null;
    return useAuthStore.getState().user;
  }

  clearStoredUser(): void {
    if (typeof window === "undefined") return;
    useAuthStore.getState().clearUser();
    localStorage.removeItem("currentUser");
  }
}

export const authService = new AuthService();
