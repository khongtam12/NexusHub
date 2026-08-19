import { Suspense } from "react";
import { SegmentsPage } from "@/features/dashboard/contacts/segments-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <SegmentsPage />
    </Suspense>
  );
}
