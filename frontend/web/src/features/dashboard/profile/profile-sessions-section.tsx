"use client";

import { useCallback, useEffect, useState } from "react";
import { App, Button } from "antd";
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
    <section className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-6">
      <h2 className="text-base font-semibold text-white">Sessions</h2>
      <p className="mt-1 text-sm text-slate-400">
        Devices signed in to your account. Signing out a device ends its access immediately.
      </p>

      <div className="mt-6">
        {failed && !sessions ? (
          <p className="text-sm text-slate-400">Couldn&apos;t load your sessions.</p>
        ) : !sessions ? (
          <p className="text-sm text-slate-500">Loading...</p>
        ) : (
          <>
            <ul className="divide-y divide-white/5">
              {sessions.map((session) => (
                <li key={session.sessionId} className="flex flex-wrap items-center justify-between gap-3 py-3">
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <span className="truncate text-sm font-medium text-white">
                        {describeDevice(session.userAgent)}
                      </span>
                      {session.current && (
                        <span className="rounded bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-semibold text-emerald-300">
                          This device
                        </span>
                      )}
                    </div>
                    <div className="mt-0.5 text-xs text-slate-500">
                      {[
                        session.ipAddress,
                        session.startedAt ? `Signed in ${formatServerTime(session.startedAt, "YYYY-MM-DD")}` : null,
                        session.lastActiveAt ? `Active ${fromNowServer(session.lastActiveAt)}` : null,
                      ]
                        .filter(Boolean)
                        .join(" · ")}
                    </div>
                  </div>
                  {!session.current && (
                    <Button
                      size="small"
                      loading={revoking === session.sessionId}
                      disabled={revoking !== null && revoking !== session.sessionId}
                      onClick={() => revokeOne(session)}
                    >
                      Sign out
                    </Button>
                  )}
                </li>
              ))}
            </ul>
            {others.length > 0 && (
              <div className="mt-4">
                <Button danger onClick={confirmRevokeOthers} disabled={revoking !== null}>
                  Sign out of all other devices
                </Button>
              </div>
            )}
          </>
        )}
      </div>
    </section>
  );
}
