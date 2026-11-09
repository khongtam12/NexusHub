"use client";

import React from "react";
import { PlusOutlined, CloseOutlined } from "@ant-design/icons";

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
    <div className="relative overflow-hidden rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 md:p-8 shadow-sm">
      <button
        type="button"
        onClick={onClose}
        className="absolute top-4 right-4 flex h-7 w-7 items-center justify-center rounded-lg text-slate-400 hover:text-white hover:bg-white/5 transition"
      >
        <CloseOutlined className="text-xs" />
      </button>

      <div className="grid grid-cols-1 md:grid-cols-12 gap-6 items-center">
        <div className="md:col-span-7 space-y-3.5">
          <h2 className="text-lg md:text-xl font-bold text-white tracking-tight">
            Streamline your support with team inboxes
          </h2>
          <p className="text-xs text-slate-300 leading-relaxed max-w-md">
            Every team you create gets a separate space in your inbox, so it&apos;s easy to assign the right messages to the right people.
          </p>

          <div className="pt-1.5 flex items-center gap-3">
            <button
              type="button"
              onClick={onCreateNew}
              className="flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/20 transition cursor-pointer"
            >
              <PlusOutlined className="text-xs" />
              New team inbox
            </button>

            <button
              type="button"
              onClick={onOpenPlanModal}
              className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-slate-200 hover:bg-white/10 hover:text-white transition cursor-pointer"
            >
              <span className="text-sm font-bold">↑</span> Learn about plans
            </button>
          </div>
        </div>

        {/* Hero Visual Mockup Container */}
        <div className="md:col-span-5 flex justify-center md:justify-end">
          <div className="relative w-full max-w-[280px] rounded-2xl border border-white/10 bg-[#0d0e12] p-3.5 shadow-2xl space-y-2.5">
            {/* Inbox Item 1 */}
            <div className="flex items-center gap-3 rounded-xl bg-[#14161f] p-2.5 border border-white/5">
              <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-indigo-500/20 text-indigo-400 font-bold text-xs">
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
            <div className="flex items-center gap-3 rounded-xl bg-[#12131a] p-2.5 border border-white/5 opacity-80">
              <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-purple-500/20 text-purple-400 font-bold text-xs">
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
