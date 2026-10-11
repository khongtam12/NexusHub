"use client";

import Link from "next/link";
import { ChangePasswordForm } from "@/components/account/change-password-form";
import type { User } from "@/services/auth.service";

export function ProfileSecuritySection({ user }: { user: User }) {
  return (
    <section className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-6">
      <h2 className="text-base font-semibold text-white">Password</h2>
      <p className="mt-1 text-sm text-slate-400">
        Changing your password signs you out on every device.
      </p>

      <div className="mt-6">
        {user.googleLinked ? (
          <div className="space-y-3 text-sm text-slate-300">
            <p>
              Your account signs in with Google. To also sign in with a password, set one through a code sent to{" "}
              <span className="font-medium text-white">{user.email}</span>.
            </p>
            <Link
              href={`/forgot-password?email=${encodeURIComponent(user.email)}`}
              className="inline-flex rounded-lg border border-white/10 bg-white/5 px-3.5 py-2 text-sm font-medium text-white transition hover:bg-white/10"
            >
              Set a password by email
            </Link>
          </div>
        ) : (
          <ChangePasswordForm
            onChanged={() => {
              window.location.href = "/login?reason=password-changed";
            }}
          />
        )}
      </div>
    </section>
  );
}
