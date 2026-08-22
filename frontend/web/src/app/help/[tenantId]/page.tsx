import { MarketingFooter, MarketingHeader } from "@/components/shell/marketing-shell";
import { HelpCenterListPage } from "@/features/help-center/help-center-list-page";

export default async function Page({ params }: { params: Promise<{ tenantId: string }> }) {
  const { tenantId } = await params;
  return (
    <div className="min-h-screen bg-white">
      <MarketingHeader />
      <HelpCenterListPage tenantId={tenantId} />
      <MarketingFooter />
    </div>
  );
}
