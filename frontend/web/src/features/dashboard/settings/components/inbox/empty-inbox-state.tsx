"use client";

import React from "react";

interface EmptyInboxStateProps {
  onCreateNew: () => void;
}

export const EmptyInboxState: React.FC<EmptyInboxStateProps> = ({ onCreateNew }) => {
  return (
    <div className="flex flex-col items-center justify-center text-center py-16 space-y-4 rounded-2xl border border-dashed border-white/10 bg-[#191b24] p-8">
      <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-white/5 text-slate-400 border border-white/10 shadow-inner">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.5} className="h-7 w-7 text-slate-400">
          <path strokeLinecap="round" strokeLinejoin="round" d="M17 21v-2a4 4 0 0 0-3-3.87M9 21v-2a4 4 0 0 0-3-3.87M12 3a4 4 0 1 0 0 8 4 4 0 0 0 0-8z" />
        </svg>
      </div>
      <div className="space-y-1">
        <h3 className="text-base font-bold text-white">No team inboxes yet</h3>
        <p className="text-xs text-slate-400 max-w-sm leading-relaxed">
          Give each team a place to see and reply to conversations.
        </p>
      </div>
      <button
        type="button"
        onClick={onCreateNew}
        className="flex items-center gap-1.5 rounded-full bg-white px-4 py-2 text-xs font-bold text-slate-900 hover:bg-slate-200 transition shadow"
      >
        <span className="text-base font-bold">+</span> Create Team inbox
      </button>
    </div>
  );
};
