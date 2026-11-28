"use client";

import { useEffect, useState } from "react";
import { useParams } from "next/navigation";
import { outboundService, type UnsubscribeInfo } from "@/services/outbound.service";

type State = "loading" | "ready" | "done" | "not_found" | "error";

export default function UnsubscribePage() {
  const params = useParams<{ token: string }>();
  const token = params?.token ?? "";
  const [state, setState] = useState<State>("loading");
  const [info, setInfo] = useState<UnsubscribeInfo | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!token) return;
    let cancelled = false;
    outboundService
      .unsubscribeInfo(token)
      .then((result) => {
        if (cancelled) return;
        setInfo(result);
        setState(result.unsubscribed ? "done" : "ready");
      })
      .catch(() => {
        if (!cancelled) setState("not_found");
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  const confirm = async () => {
    setSubmitting(true);
    try {
      const result = await outboundService.unsubscribe(token);
      setInfo(result);
      setState("done");
    } catch {
      setState("error");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-50 px-4">
      <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-8 text-center shadow-sm">
        {state === "loading" && <p className="text-sm text-slate-500">Loading...</p>}
        {state === "not_found" && (
          <>
            <h1 className="text-lg font-semibold text-slate-900">Invalid link</h1>
            <p className="mt-2 text-sm text-slate-500">This unsubscribe link does not exist or has expired.</p>
          </>
        )}
        {state === "ready" && (
          <>
            <h1 className="text-lg font-semibold text-slate-900">Unsubscribe from emails</h1>
            <p className="mt-2 text-sm text-slate-500">
              You will no longer receive campaign emails sent to <b>{info?.maskedEmail}</b>.
            </p>
            <button
              type="button"
              onClick={confirm}
              disabled={submitting}
              className="mt-6 w-full rounded-lg bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-slate-800 disabled:opacity-60"
            >
              {submitting ? "Processing..." : "Unsubscribe"}
            </button>
          </>
        )}
        {state === "done" && (
          <>
            <h1 className="text-lg font-semibold text-slate-900">Unsubscribed</h1>
            <p className="mt-2 text-sm text-slate-500">
              <b>{info?.maskedEmail}</b> will no longer receive campaign emails.
            </p>
          </>
        )}
        {state === "error" && (
          <>
            <h1 className="text-lg font-semibold text-slate-900">Unable to unsubscribe</h1>
            <p className="mt-2 text-sm text-slate-500">Something went wrong. Please try again later.</p>
          </>
        )}
      </div>
    </main>
  );
}
