"use client";

import { useState } from "react";
import { BookOpen, ChevronDown, HelpCircle, ExternalLink } from "lucide-react";

export function EmailHeader() {
  const [isLearnOpen, setIsLearnOpen] = useState(false);

  return (
    <div className="flex items-center justify-between px-6 h-[68px] border-b border-[#2A2D37]/50">
      {/* Left logo & title */}
      <div className="flex items-center gap-2.5">
        <div className="w-[18px] h-[18px] rounded-[3px] border-[1.5px] border-white flex items-center justify-center bg-transparent">
          <div className="w-[6px] h-[6px] bg-white rounded-[0.5px]" />
        </div>
        <h1 className="text-[20px] font-semibold text-white tracking-tight">Email</h1>
      </div>

      {/* Right Learn Pill Button */}
      <div className="relative">
        <button
          type="button"
          onClick={() => setIsLearnOpen(!isLearnOpen)}
          className="flex items-center gap-2 px-3.5 py-2 bg-[#292C36] hover:bg-[#323642] text-white text-xs font-medium rounded-full transition shadow-sm cursor-pointer border border-[#3A3D49]"
        >
          <BookOpen className="w-3.5 h-3.5 text-[#D8DAE5]" />
          <span>Learn</span>
          <ChevronDown className={`w-3.5 h-3.5 text-[#A1A3AF] transition-transform duration-200 ${isLearnOpen ? "rotate-180" : ""}`} />
        </button>

        {isLearnOpen && (
          <div className="absolute right-0 mt-2 w-56 rounded-xl bg-[#232631] border border-[#353843] shadow-xl py-1.5 z-50 text-xs">
            <a
              href="https://intercom.com/help"
              target="_blank"
              rel="noreferrer"
              className="flex items-center gap-2 px-3.5 py-2 text-[#D0D1D6] hover:bg-[#2F3240] hover:text-white transition"
              onClick={() => setIsLearnOpen(false)}
            >
              <HelpCircle className="w-3.5 h-3.5 text-slate-400" />
              <span>Email Support Guide</span>
              <ExternalLink className="w-3 h-3 ml-auto text-slate-500" />
            </a>
            <a
              href="https://intercom.com/help"
              target="_blank"
              rel="noreferrer"
              className="flex items-center gap-2 px-3.5 py-2 text-[#D0D1D6] hover:bg-[#2F3240] hover:text-white transition"
              onClick={() => setIsLearnOpen(false)}
            >
              <BookOpen className="w-3.5 h-3.5 text-slate-400" />
              <span>Fin AI Agent Setup</span>
              <ExternalLink className="w-3 h-3 ml-auto text-slate-500" />
            </a>
          </div>
        )}
      </div>
    </div>
  );
}
