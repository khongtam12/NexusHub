"use client";

import { useCallback, useEffect, useState } from "react";
import { App } from "antd";
import { DesktopOutlined, MobileOutlined, LogoutOutlined } from "@ant-design/icons";
import { formatServerTime, fromNowServer } from "@/lib/datetime";
import { authService, type UserSession } from "@/services/auth.service";
import { describeDevice } from "./user-agent";

export function ProfileSessionsSection() {
  const { modal, message } = App.useApp();
  const [sessions, setSessions] = useState<UserSession[] | null>(null);
  const [failed, setFailed] = useState(false);
  const [revoking, setRevoking] = useState<string | null>(null);

  const load = useCallback(async () => {
    try {
      setSessions(await authService.listSessions());
      setFailed(false);
    } catch {
      setFailed(true);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    authService
      .listSessions()
      .then((loaded) => {
        if (!cancelled) setSessions(loaded);
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const revokeOne = async (session: UserSession) => {
    setRevoking(session.sessionId);
    try {
      await authService.revokeSession(session.sessionId);
      message.success(`Signed out ${describeDevice(session.userAgent)}.`);
      await load();
    } catch {
      message.error("Couldn't sign out that device. Try again.");
    } finally {
      setRevoking(null);
    }
  };

  const confirmRevokeOthers = () => {
    modal.confirm({
      title: "Sign out of all other devices?",
      content: "Every device except this one will be signed out immediately.",
      okText: "Sign out",
      okButtonProps: { danger: true },
      onOk: async () => {
        try {
          const revoked = await authService.revokeOtherSessions();
          message.success(revoked === 1 ? "Signed out 1 device." : `Signed out ${revoked} devices.`);
          await load();
        } catch {
          message.error("Couldn't sign out the other devices. Try again.");
        }
      },
    });
  };

  const others = sessions?.filter((session) => !session.current) ?? [];

  return (
    <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <DesktopOutlined className="text-xs text-white" />
            <h2 className="text-sm font-bold text-white tracking-tight">Active Sessions</h2>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">
            Devices currently signed in to your account. Revoking a session will terminate its access immediately.
          </p>
        </div>

        {others.length > 0 && (
          <button
            type="button"
            onClick={confirmRevokeOthers}
            disabled={revoking !== null}
            className="flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-xs font-medium text-slate-300 hover:text-rose-400 hover:bg-rose-500/10 hover:border-rose-500/20 transition disabled:opacity-50 cursor-pointer"
          >
            <LogoutOutlined className="text-xs" />
            Sign out other devices
          </button>
        )}
      </div>

      <div>
        {failed && !sessions ? (
          <div className="rounded-xl border border-rose-500/20 bg-rose-500/10 p-3 text-xs text-rose-300">
            Could not load active sessions. Please try refreshing.
          </div>
        ) : !sessions ? (
          <div className="flex items-center gap-2 py-4 text-xs text-slate-500">
            <div className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
            <span>Loading active sessions...</span>
          </div>
        ) : (
          <div className="divide-y divide-white/5 rounded-xl border border-white/5 bg-[#0d0e12] px-4">
            {sessions.map((session) => {
              const isMobile = /mobile|android|iphone|ipad/i.test(session.userAgent || "");
              return (
                <div key={session.sessionId} className="flex flex-wrap items-center justify-between gap-3 py-3.5 first:pt-3.5 last:pb-3.5">
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/5 text-white border border-white/5">
                      {isMobile ? <MobileOutlined className="text-sm" /> : <DesktopOutlined className="text-sm" />}
                    </div>
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="truncate text-xs md:text-sm font-semibold text-white">
                          {describeDevice(session.userAgent)}
                        </span>
                        {session.current && (
                          <span className="inline-flex items-center gap-1 rounded-md bg-emerald-500/15 border border-emerald-500/25 px-1.5 py-0.5 text-[10px] font-medium text-emerald-300">
                            <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                            This device
                          </span>
                        )}
                      </div>
                      <div className="mt-0.5 text-[11px] text-slate-400 font-mono">
                        {[
                          session.ipAddress,
                          session.startedAt ? `Signed in ${formatServerTime(session.startedAt, "YYYY-MM-DD")}` : null,
                          session.lastActiveAt ? `Active ${fromNowServer(session.lastActiveAt)}` : null,
                        ]
                          .filter(Boolean)
                          .join(" • ")}
                      </div>
                    </div>
                  </div>

                  {!session.current && (
                    <button
                      type="button"
                      disabled={revoking !== null && revoking !== session.sessionId}
                      onClick={() => revokeOne(session)}
                      className="rounded-lg border border-white/10 bg-white/5 px-2.5 py-1 text-xs font-medium text-slate-300 hover:text-rose-400 hover:bg-rose-500/10 hover:border-rose-500/20 transition cursor-pointer disabled:opacity-40"
                    >
                      {revoking === session.sessionId ? "Revoking..." : "Sign out"}
                    </button>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>
    </section>
  );
}
