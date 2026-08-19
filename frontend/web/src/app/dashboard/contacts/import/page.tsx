import { Suspense } from "react";
import { ImportContactsPage } from "@/features/dashboard/contacts/import-contacts-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <ImportContactsPage />
    </Suspense>
  );
}
