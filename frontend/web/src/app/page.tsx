import { MarketingFooter, MarketingHeader } from "@/components/shell/marketing-shell";
import { MarketingHome } from "@/features/marketing/marketing-home";

export default function HomePage() {
  return (
    <div className="min-h-screen bg-[#FAFAFB] text-slate-900">
      <MarketingHeader />
      <MarketingHome />
      <MarketingFooter />
    </div>
  );
}
