import { create } from "zustand";
import { createJSONStorage, persist } from "zustand/middleware";

import type { User } from "@/services/auth.service";

const noopStorage = {
  getItem: () => null,
  setItem: () => undefined,
  removeItem: () => undefined,
};

type AuthState = {
  user: User | null;
  isAuthenticated: boolean;
  sessionConfirmed: boolean;
  loading: boolean;
  error: string | null;
  initialized: boolean;
  setUser: (user: User | null) => void;
  clearUser: () => void;
  setLoading: (loading: boolean) => void;
  setError: (error: string | null) => void;
  setInitialized: (initialized: boolean) => void;
};

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      user: null,
      isAuthenticated: false,
      sessionConfirmed: false,
      loading: false,
      error: null,
      initialized: false,

      setUser: (user) =>
        set((state) => {
          if (typeof window !== "undefined") {
            if (!user) {
              localStorage.removeItem("activeWorkspaceId");
            } else if (
              state.user?.id !== user.id ||
              !localStorage.getItem("activeWorkspaceId")
            ) {
              if (user.lastActiveTenantId) {
                localStorage.setItem(
                  "activeWorkspaceId",
                  user.lastActiveTenantId,
                );
              } else {
                localStorage.removeItem("activeWorkspaceId");
              }
              window.dispatchEvent(new CustomEvent("workspace-changed"));
            }
          }
          return {
            user,
            isAuthenticated: !!user,
            sessionConfirmed: !!user,
            error: null,
          };
        }),

      clearUser: () => {
        if (typeof window !== "undefined") {
          localStorage.removeItem("activeWorkspaceId");
          window.dispatchEvent(new CustomEvent("workspace-changed"));
        }
        return set({
          user: null,
          isAuthenticated: false,
          sessionConfirmed: false,
          error: null,
        });
      },

      setLoading: (loading) => set({ loading }),

      setError: (error) => set({ error }),

      setInitialized: (initialized) => set({ initialized }),
    }),
    {
      name: "auth-storage",
      storage: createJSONStorage(() =>
        typeof window === "undefined" ? noopStorage : localStorage,
      ),
      partialize: (state) => ({
        user: state.user,
        isAuthenticated: state.isAuthenticated,
      }),
    },
  ),
);
