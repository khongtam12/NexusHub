"use client";

import { useEffect } from "react";

import { authService } from "@/services/auth.service";
import { useAuthStore } from "@/stores/auth-store";

export function AuthBootstrap() {
  const initialized = useAuthStore((state) => state.initialized);
  const setLoading = useAuthStore((state) => state.setLoading);
  const setInitialized = useAuthStore((state) => state.setInitialized);
  const clearUser = useAuthStore((state) => state.clearUser);
  const setError = useAuthStore((state) => state.setError);

  useEffect(() => {
    if (initialized) return;

    let active = true;

    const bootstrap = async () => {
      setLoading(true);
      setError(null);

      try {
        const user = await authService.getCurrentUser();
        if (!active) return;

        if (user) {
          return;
        }

        clearUser();
      } finally {
        if (active) {
          setLoading(false);
          setInitialized(true);
        }
      }
    };

    void bootstrap();

    return () => {
      active = false;
    };
  }, [initialized, setLoading, setInitialized, clearUser, setError]);

  return null;
}
