import { Suspense } from "react";
import { KnowledgePage } from "@/features/dashboard/knowledge/knowledge-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <KnowledgePage />
    </Suspense>
  );
}
