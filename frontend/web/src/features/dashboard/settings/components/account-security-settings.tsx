"use client";

import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { ChangePasswordForm } from "@/components/account/change-password-form";
import { useAuthStore } from "@/stores/auth-store";

/**
 * Personal account security (change password). The settings area has no antd provider of its own, so
 * it is wrapped here, the same way the admin login page does it. Hidden for Google-linked accounts:
 * an account created through Google has a random password nobody knows, so "current password" can
 * never be supplied. The sidebar entry is hidden too; this text covers a direct link to the tab.
 */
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
