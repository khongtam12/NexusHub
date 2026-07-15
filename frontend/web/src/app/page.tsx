import { MarketingFooter, MarketingHeader } from "@/components/shell/marketing-shell";
import { MarketingHome } from "@/features/marketing/marketing-home";

export default function HomePage() {
  return (
    <div className="min-h-screen bg-[radial-gradient(circle_at_top,_rgba(255,255,255,0.88),_rgba(246,242,235,1)_48%)]">
      <MarketingHeader />
      <MarketingHome />
      <MarketingFooter />
    </div>
  );
}
