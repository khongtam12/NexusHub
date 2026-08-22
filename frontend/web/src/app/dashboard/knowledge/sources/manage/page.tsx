import { Suspense } from "react";
import { ManageSourcesPage } from "@/features/dashboard/knowledge/manage-sources-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <ManageSourcesPage />
    </Suspense>
  );
}
