"use client";

import { useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Spin } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { githubConnectionService } from "@/services/github-connection.service";

export function GithubCallbackPage() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const [status, setStatus] = useState<"working" | "error">("working");
  const [errorMessage, setErrorMessage] = useState("");

  useEffect(() => {
    const installationId = searchParams.get("installation_id");
    const state = searchParams.get("state");
    if (!installationId || !state) {
      setStatus("error");
      setErrorMessage("Missing installation_id or state in the redirect from GitHub.");
      return;
    }

    githubConnectionService
      .completeCallback(installationId, state)
      .then((connection) => {
        toast.success(
          connection.githubAccountLogin ? `Connected as ${connection.githubAccountLogin}` : "GitHub connected"
        );
        router.replace("/dashboard/knowledge/sources/manage?connectorKind=GITHUB");
      })
      .catch((err) => {
        setStatus("error");
        setErrorMessage(err instanceof ApiError ? err.message : "Failed to complete GitHub connection");
      });
  }, []);

  return (
    <div className="flex h-[60vh] flex-col items-center justify-center gap-3 p-6 text-center">
      {status === "working" ? (
        <>
          <Spin size="large" />
          <p className="text-sm text-slate-400">Completing GitHub connection…</p>
        </>
      ) : (
        <>
          <p className="max-w-md text-sm text-red-400">{errorMessage}</p>
          <button
            type="button"
            className="text-sm text-orange-400 underline"
            onClick={() => router.push("/dashboard/knowledge/sources/manage")}
          >
            Back to Manage sources
          </button>
        </>
      )}
    </div>
  );
}
