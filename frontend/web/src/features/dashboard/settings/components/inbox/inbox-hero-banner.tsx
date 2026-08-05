"use client";

import React from "react";

interface InboxHeroBannerProps {
  onClose: () => void;
  onCreateNew: () => void;
  onOpenPlanModal: () => void;
}

export const InboxHeroBanner: React.FC<InboxHeroBannerProps> = ({
  onClose,
  onCreateNew,
  onOpenPlanModal,
}) => {
  return (
    <div className="relative overflow-hidden rounded-xl border border-white/10 bg-[#232632] p-6 md:p-8 shadow-xl">
      <button
        type="button"
        onClick={onClose}
        className="absolute top-4 right-4 flex h-6 w-6 items-center justify-center rounded text-slate-400 hover:text-white transition"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4">
          <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
        </svg>
      </button>

      <div className="grid grid-cols-1 md:grid-cols-12 gap-6 items-center">
        <div className="md:col-span-7 space-y-4">
          <h2 className="text-lg md:text-xl font-bold text-white">
            Streamline your support with team inboxes
          </h2>
          <p className="text-xs text-slate-300 leading-relaxed max-w-md">
            Every team you create gets a separate space in your inbox, so it's easy to assign the right messages to the right people.
          </p>

          <div className="pt-2 flex items-center gap-3">
            <button
              type="button"
              onClick={onCreateNew}
              className="flex items-center gap-1.5 rounded-full bg-white px-4 py-2 text-xs font-bold text-slate-900 hover:bg-slate-200 transition"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={3} className="h-3.5 w-3.5">
                <path strokeLinecap="round" strokeLinejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
              </svg>
              New team inbox
            </button>

            <button
              type="button"
              onClick={onOpenPlanModal}
              className="flex items-center gap-1.5 rounded-full bg-[#d0c6f5] px-4 py-2 text-xs font-bold text-[#3a2d6b] hover:bg-[#b8a7f0] transition shadow"
            >
              <span className="text-sm font-black">↑</span> Get the feature
            </button>
          </div>
        </div>

        {/* Hero Visual Mockup Container */}
        <div className="md:col-span-5 flex justify-center md:justify-end">
          <div className="relative w-full max-w-[280px] rounded-2xl border border-white/10 bg-[#191b24] p-3.5 shadow-2xl space-y-2.5">
            {/* Inbox Item 1 */}
            <div className="flex items-center gap-3 rounded-xl bg-[#232634] p-2.5 border border-white/5">
              <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-orange-500/20 text-orange-400 font-bold text-xs">
                #
              </div>
              <div className="flex-1 min-w-0">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-bold text-white truncate">Sales Support</span>
                  <span className="text-[10px] text-slate-400">12m</span>
                </div>
                <div className="flex items-center gap-1.5 mt-0.5">
                  <div className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                  <span className="text-[10px] text-slate-400 truncate">3 agents active</span>
                </div>
              </div>
            </div>

            {/* Inbox Item 2 */}
            <div className="flex items-center gap-3 rounded-xl bg-[#1c1e28] p-2.5 border border-white/5 opacity-80">
              <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-sky-500/20 text-sky-400 font-bold text-xs">
                @
              </div>
              <div className="flex-1 min-w-0">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-bold text-slate-200 truncate">Technical VIP</span>
                  <span className="text-[10px] text-slate-500">1h</span>
                </div>
                <div className="flex items-center gap-1.5 mt-0.5">
                  <div className="h-1.5 w-1.5 rounded-full bg-amber-400" />
                  <span className="text-[10px] text-slate-500 truncate">Round Robin</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
