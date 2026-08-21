import { Suspense } from "react";
import { ContactsPage } from "@/features/dashboard/contacts/contacts-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <ContactsPage />
    </Suspense>
  );
}
