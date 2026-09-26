"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";

export function DashboardRoleGuard() {
  const router = useRouter();
  const initialized = useAuthStore((state) => state.initialized);
  const systemRole = useAuthStore((state) => state.user?.systemRole);

  useEffect(() => {
    if (!initialized) return;
    if (systemRole && systemRole !== "USER") {
      router.replace("/admin");
    }
  }, [initialized, systemRole, router]);

  return null;
}
