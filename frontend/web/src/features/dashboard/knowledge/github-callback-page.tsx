"use client";

import { useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Spin } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { githubConnectionService } from "@/services/github-connection.service";

// Giai đoạn B5 P4 (knowledge-b5-github-oauth-connector-plan-v0.1.md §4.2) --
// GitHub KHÔNG gọi thẳng backend, redirect trình duyệt người dùng sang ĐÚNG
// route này (khai báo cố định trong Setup URL của GitHub App). Trang này
// đọc installation_id + state từ query string, tự POST lại backend qua
// apiClient đã xác thực (đã có X-Tenant-Id/X-User-Id từ session đang đăng
// nhập) -- xem javadoc GithubConnectionController.callback().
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
    // Chỉ chạy 1 lần lúc mount -- đọc query string cố định, không phụ thuộc
    // state nào khác sẽ đổi lại.
    // eslint-disable-next-line react-hooks/exhaustive-deps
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
