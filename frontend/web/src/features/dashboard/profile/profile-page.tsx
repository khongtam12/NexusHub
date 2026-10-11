"use client";

import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { useAuthStore } from "@/stores/auth-store";
import { ProfileInfoSection } from "./profile-info-section";
import { ProfileSecuritySection } from "./profile-security-section";
import { ProfileWorkspacesSection } from "./profile-workspaces-section";

export function ProfilePage() {
  const user = useAuthStore((state) => state.user);

  if (!user) {
    return (
      <div className="flex h-full items-center justify-center bg-[#090a0d] text-sm text-slate-400">
        Loading your profile...
      </div>
    );
  }

  return (
    <CrmAntdProvider>
      <div className="h-full overflow-y-auto bg-[#090a0d] px-4 py-8 sm:px-8">
        <div className="mx-auto w-full max-w-2xl space-y-6">
          <div>
            <h1 className="text-xl font-bold tracking-tight text-white">Profile</h1>
            <p className="mt-1 text-sm text-slate-400">Manage your personal details, password and workspaces.</p>
          </div>
          <ProfileInfoSection key={user.id} user={user} />
          <ProfileSecuritySection user={user} />
          <ProfileWorkspacesSection user={user} />
        </div>
      </div>
    </CrmAntdProvider>
  );
}
