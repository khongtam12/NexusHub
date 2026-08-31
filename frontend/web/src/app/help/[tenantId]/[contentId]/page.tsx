import { HelpCenterDetailPage } from "@/features/help-center/help-center-detail-page";

export default async function Page({
  params,
}: {
  params: Promise<{ tenantId: string; contentId: string }>;
}) {
  const { tenantId, contentId } = await params;
  return <HelpCenterDetailPage tenantId={tenantId} contentId={contentId} />;
}
