import { Suspense } from "react";
import { ContentEditorPage } from "@/features/dashboard/knowledge/content-editor-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <ContentEditorPage />
    </Suspense>
  );
}
