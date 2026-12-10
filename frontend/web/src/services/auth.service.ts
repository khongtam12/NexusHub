import { ConversationAccessScope } from "@/hooks/use-permissions";
import { apiClient, ApiError, setIntentionalSignOut } from "./api";
import { clearSessionEndedNotice } from "@/lib/session-notice";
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
  googleLinked?: boolean;
}

export interface UserSession {
  sessionId: string;
  userAgent: string | null;
  ipAddress: string | null;
  startedAt: string | null;
  lastActiveAt: string | null;
  current: boolean;
}

export interface UpdateProfilePayload {
  firstName: string;
  lastName: string;
  avatarUrl: string;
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
  avatarUrl?: string;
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

    setIntentionalSignOut(false);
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

    setIntentionalSignOut(false);
    const user = await this.getCurrentUser();
    if (!user) {
      throw new ApiError(401, "Unable to load your account profile.");
    }

    return user;
  }

  async logout(): Promise<void> {
    setIntentionalSignOut(true);
    clearSessionEndedNotice();
    try {
      await apiClient.post("/auth/logout");
    } catch (error) {
      console.error("Logout request failed:", error);
    } finally {
      this.clearStoredUser();
    }
  }

  async changePassword(payload: { currentPassword: string; newPassword: string }): Promise<void> {
    setIntentionalSignOut(true);
    try {
      await apiClient.post("/auth/change-password", payload);
      clearSessionEndedNotice();
      this.clearStoredUser();
    } catch (error) {
      setIntentionalSignOut(false);
      throw error;
    }
  }

  async updateProfile(payload: UpdateProfilePayload): Promise<User | null> {
    const response = await apiClient.patch<BackendResponse<CurrentUserDto>>("/auth/me", payload);
    const dto = response.data?.data;
    const current = useAuthStore.getState().user;
    if (!dto || !current) return current;

    const updated: User = {
      ...current,
      firstName: dto.firstName,
      lastName: dto.lastName,
      avatarUrl: dto.avatarUrl,
      name: [dto.firstName, dto.lastName].filter(Boolean).join(" ") || dto.email,
    };
    useAuthStore.getState().setUser(updated);
    return updated;
  }

  async listSessions(): Promise<UserSession[]> {
    const response = await apiClient.get<BackendResponse<UserSession[]>>("/auth/sessions");
    return response.data?.data ?? [];
  }

  async revokeSession(sessionId: string): Promise<void> {
    await apiClient.delete(`/auth/sessions/${encodeURIComponent(sessionId)}`);
  }

  async signOutWorkspaceTeammates(): Promise<number> {
    const response = await apiClient.post<BackendResponse<{ signedOut: number }>>(
      "/auth/workspace-sessions/sign-out-all"
    );
    return response.data?.data?.signedOut ?? 0;
  }

  async revokeOtherSessions(): Promise<number> {
    const response = await apiClient.post<BackendResponse<{ revoked: number }>>("/auth/sessions/revoke-others");
    return response.data?.data?.revoked ?? 0;
  }

  async requestPasswordReset(email: string): Promise<void> {
    await apiClient.post("/auth/forgot-password", { email });
  }

  async resetPassword(payload: { email: string; otpCode: string; newPassword: string }): Promise<void> {
    await apiClient.post("/auth/reset-password", payload);
    this.clearStoredUser();
  }

  async getCurrentUser({
    allowCachedOnError = true,
    signal,
  }: { allowCachedOnError?: boolean; signal?: AbortSignal } = {}): Promise<User | null> {
    if (typeof window === "undefined") return null;

    try {
      const response = await apiClient.get<BackendResponse<CurrentUserDto>>(
        "/auth/me",
        { signal }
      );

      if (signal?.aborted) return null;
      const dto = response.data?.data;
      if (!dto) return null;

      const user: User = {
        id: dto.id,
        email: dto.email,
        firstName: dto.firstName,
        lastName: dto.lastName,
        avatarUrl: dto.avatarUrl,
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

      setIntentionalSignOut(false);
      useAuthStore.getState().setUser(user);
      return user;
    } catch (error) {
      if (signal?.aborted) return null;
      if (error instanceof ApiError && (error.status === 401 || error.status === 403)) {
        return null;
      }

      if (!allowCachedOnError) throw error;
      return useAuthStore.getState().user;
    }
  }

  async persistActiveTenant(tenantId: string): Promise<void> {
    await apiClient.put("/auth/active-tenant", { tenantId });
  }

  async updateActiveTenant(tenantId: string): Promise<void> {
    try {
      await this.persistActiveTenant(tenantId);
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
