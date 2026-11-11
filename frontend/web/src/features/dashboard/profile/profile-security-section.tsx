"use client";

import Link from "next/link";
import { KeyOutlined, GoogleOutlined } from "@ant-design/icons";
import { ChangePasswordForm } from "@/components/account/change-password-form";
import type { User } from "@/services/auth.service";

export function ProfileSecuritySection({ user }: { user: User }) {
  return (
    <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-5 shadow-sm">
      <div>
        <div className="flex items-center gap-2">
          <KeyOutlined className="text-xs text-white" />
          <h2 className="text-sm font-bold text-white tracking-tight">Password & Authentication</h2>
        </div>
        <p className="text-xs text-slate-400 mt-0.5">
          Changing your password will sign you out of all active sessions across other devices for security.
        </p>
      </div>

      <div>
        {user.googleLinked ? (
          <div className="space-y-3.5 rounded-xl border border-white/5 bg-[#0d0e12] p-5">
            <div className="flex items-start gap-3">
              <GoogleOutlined className="text-sm text-slate-400 shrink-0 mt-0.5" />
              <div className="space-y-1">
                <p className="text-xs text-slate-300 leading-relaxed">
                  Your account is linked with Google Single Sign-On. To also enable password sign-in, request a reset code sent to{" "}
                  <span className="font-semibold text-white">{user.email}</span>.
                </p>
              </div>
            </div>
            <Link
              href={`/forgot-password?email=${encodeURIComponent(user.email)}`}
              className="inline-flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-semibold text-white transition hover:bg-white/10"
            >
              Set password via email &rarr;
            </Link>
          </div>
        ) : (
          <div className="rounded-xl border border-white/5 bg-[#0d0e12] p-5">
            <ChangePasswordForm
              onChanged={() => {
                window.location.href = "/login?reason=password-changed";
              }}
            />
          </div>
        )}
      </div>
    </section>
  );
}
