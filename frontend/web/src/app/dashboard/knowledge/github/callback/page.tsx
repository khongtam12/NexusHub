import { Suspense } from "react";
import { GithubCallbackPage } from "@/features/dashboard/knowledge/github-callback-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <GithubCallbackPage />
    </Suspense>
  );
}
