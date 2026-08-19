import { Suspense } from "react";
import { CompaniesPage } from "@/features/dashboard/companies/companies-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <CompaniesPage />
    </Suspense>
  );
}
