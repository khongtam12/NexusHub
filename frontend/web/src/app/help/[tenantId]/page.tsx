import { HelpCenterListPage } from "@/features/help-center/help-center-list-page";

export default async function Page({
  params,
  searchParams,
}: {
  params: Promise<{ tenantId: string }>;
  searchParams: Promise<{ q?: string }>;
}) {
  const { tenantId } = await params;
  const { q } = await searchParams;
  return <HelpCenterListPage tenantId={tenantId} initialQuery={q ?? ""} />;
}
