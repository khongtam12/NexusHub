"use client";

import { useEffect, useState } from "react";
import { UserOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { useAuthStore } from "@/stores/auth-store";
import { workspaceService, type WorkspaceResponse } from "@/services/workspace.service";
import { ProfileAvailabilitySection } from "./profile-availability-section";
import { ProfileInfoSection } from "./profile-info-section";
import { ProfilePerformanceSection } from "./profile-performance-section";
import { ProfileSecuritySection } from "./profile-security-section";
import { ProfileSessionsSection } from "./profile-sessions-section";
import { ProfileWorkspacesSection } from "./profile-workspaces-section";

export function ProfilePage() {
  const user = useAuthStore((state) => state.user);
  const userId = user?.id;
  const [workspaces, setWorkspaces] = useState<WorkspaceResponse[] | null>(null);
  const [workspacesFailed, setWorkspacesFailed] = useState(false);

  useEffect(() => {
    if (!userId) return;
    let cancelled = false;
    workspaceService
      .getWorkspacesByUserId(userId)
      .then((loaded) => {
        if (!cancelled) setWorkspaces(loaded);
      })
      .catch(() => {
        if (!cancelled) setWorkspacesFailed(true);
      });
    return () => {
      cancelled = true;
    };
  }, [userId]);

  if (!user) {
    return (
      <div className="flex h-full items-center justify-center bg-[#090a0d] text-xs text-slate-500">
        <div className="flex flex-col items-center gap-3">
          <div className="h-6 w-6 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
          <span>Loading your profile...</span>
        </div>
      </div>
    );
  }

  return (
    <CrmAntdProvider>
      <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
        {/* Top Header Bar */}
        <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
          <div className="flex items-center gap-3">
            <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/5 border border-white/10 text-white">
              <UserOutlined className="text-sm text-white" />
            </span>
            <div>
              <h1 className="text-lg font-bold text-white tracking-tight">Profile</h1>
              <p className="text-xs text-slate-400 hidden sm:block">
                Manage your personal details, availability status, security, and workspaces.
              </p>
            </div>
          </div>
        </div>

        {/* Scrollable Content Body */}
        <div className="flex-1 overflow-y-auto px-6 py-6 sm:px-8">
          <div className="mx-auto w-full max-w-4xl space-y-6 pb-12">
            <ProfileInfoSection key={user.id} user={user} />
            <ProfileAvailabilitySection />
            <ProfilePerformanceSection workspaces={workspaces} />
            <ProfileSecuritySection user={user} />
            <ProfileSessionsSection />
            <ProfileWorkspacesSection user={user} workspaces={workspaces} workspacesFailed={workspacesFailed} />
          </div>
        </div>
      </div>
    </CrmAntdProvider>
  );
}
