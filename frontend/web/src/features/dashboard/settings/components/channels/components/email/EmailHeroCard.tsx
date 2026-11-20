"use client";

import { useState } from "react";
import { BookOpen, X } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { InboxMockupPreview } from "./InboxMockupPreview";

interface EmailHeroCardProps {
  onConnectClick?: () => void;
}

export function EmailHeroCard({ onConnectClick }: EmailHeroCardProps) {
  const [isVisible, setIsVisible] = useState(true);

  if (!isVisible) return null;

  return (
    <div className="relative mx-6 mt-6 mb-6 rounded-[14px] border border-[#343741] bg-[#292C35] p-9 min-h-[285px] overflow-hidden transition-all shadow-sm">
      {/* Small X Close button at top right */}
      <button
        type="button"
        onClick={() => setIsVisible(false)}
        className="absolute top-4 right-4 p-1.5 text-[#A1A3AF] hover:text-white hover:bg-white/10 rounded-full transition cursor-pointer"
        title="Dismiss banner"
      >
        <X className="w-[18px] h-[18px]" />
      </button>

      {/* 2-Column Layout */}
      <div className="grid grid-cols-1 lg:grid-cols-[1fr_auto] gap-8 items-center">
        {/* Left Column */}
        <div className="space-y-4 max-w-[520px]">
          <h2 className="text-[21px] font-bold text-[#F4F4F5] leading-snug tracking-tight">
            Support customers over email, right from your Inbox
          </h2>
          <p className="text-[14px] text-[#D0D1D6] leading-[1.5]">
            Use email to manage customer conversations alongside other channels in the Inbox. Set up automatic replies with Fin AI Agent and use Outbound to schedule targeted messages.
          </p>

          {/* Action Links */}
          <div className="flex items-center gap-6 pt-2">
            <button
              type="button"
              onClick={onConnectClick}
              className="flex items-center gap-2 text-[14px] font-medium text-white hover:text-orange-400 transition cursor-pointer"
            >
              <BookOpen className="w-4 h-4 text-white" />
              <span>Connect to email</span>
            </button>

            <button
              type="button"
              onClick={() => toast.info("Open Fin AI Agent → Channels to enable AI replies on your email channel.")}
              className="flex items-center gap-2 text-[14px] font-medium text-white hover:text-orange-400 transition cursor-pointer"
            >
              <BookOpen className="w-4 h-4 text-white" />
              <span>Deploy Fin AI Agent over email</span>
            </button>
          </div>
        </div>

        {/* Right Column: HTML/CSS Mockup Preview */}
        <div className="flex justify-end">
          <InboxMockupPreview />
        </div>
      </div>
    </div>
  );
}
