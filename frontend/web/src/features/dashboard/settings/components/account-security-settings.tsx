"use client";

import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { ChangePasswordForm } from "@/components/account/change-password-form";
import { useAuthStore } from "@/stores/auth-store";

export function AccountSecuritySettings() {
  const googleLinked = useAuthStore((state) => state.user?.googleLinked);

  return (
    <div className="flex-1 overflow-y-auto bg-[#090a0d] p-8">
      <div className="mx-auto w-full max-w-xl">
        <h2 className="text-xl font-bold tracking-tight text-white">Password</h2>
        <p className="mb-6 mt-1 text-sm text-slate-400">
          Change the password you use to sign in to your account.
        </p>

        {googleLinked ? (
          <p className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-4 text-sm text-slate-300">
            Your account is signed in with Google, so there is no password to change here.
          </p>
        ) : (
          <CrmAntdProvider>
            <div className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-6">
              <ChangePasswordForm
                onChanged={() => {
                  window.location.href = "/login?reason=password-changed";
                }}
              />
            </div>
          </CrmAntdProvider>
        )}
      </div>
    </div>
  );
}
