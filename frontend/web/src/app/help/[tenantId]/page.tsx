import { HelpCenterListPage } from "@/features/help-center/help-center-list-page";

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D22 -- KHONG con boc
// MarketingHeader/MarketingFooter cua NexusHub: trang nay danh cho khach
// hang cuoi cua tenant, khong phai khach truy cap trang gioi thieu san pham.
// Vo rieng nam trong HelpCenterShell.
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
