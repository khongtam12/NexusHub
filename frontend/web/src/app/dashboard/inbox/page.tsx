import { Suspense } from "react";
import { InboxPageFeature } from "@/features/dashboard/inbox/inbox-page";

export default function InboxPage() {
  return (
    <Suspense fallback={null}>
      <InboxPageFeature />
    </Suspense>
  );
}
