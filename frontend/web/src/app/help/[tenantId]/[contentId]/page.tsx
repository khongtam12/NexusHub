import { MarketingFooter, MarketingHeader } from "@/components/shell/marketing-shell";
import { HelpCenterDetailPage } from "@/features/help-center/help-center-detail-page";

export default async function Page({
  params,
}: {
  params: Promise<{ tenantId: string; contentId: string }>;
}) {
  const { tenantId, contentId } = await params;
  return (
    <div className="min-h-screen bg-white">
      <MarketingHeader />
      <HelpCenterDetailPage tenantId={tenantId} contentId={contentId} />
      <MarketingFooter />
    </div>
  );
}
