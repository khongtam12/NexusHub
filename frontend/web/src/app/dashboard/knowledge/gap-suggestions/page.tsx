import { Suspense } from "react";
import { GapSuggestionsPage } from "@/features/dashboard/knowledge/gap-suggestions-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <GapSuggestionsPage />
    </Suspense>
  );
}
