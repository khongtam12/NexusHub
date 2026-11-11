import { Suspense } from "react";
import { OutboundPage } from "@/features/dashboard/outbound/outbound-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <OutboundPage />
    </Suspense>
  );
}
