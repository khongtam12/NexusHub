"use client";

import React from "react";

export interface ReplyTimeConfig {
  enabled: boolean;
  expectedReplyTime: "MINUTES" | "HOURLY" | "DAILY";
}

interface ReplyTimeSettingCardProps {
  config: ReplyTimeConfig;
  onChange: (config: ReplyTimeConfig) => void;
}

export const ReplyTimeSettingCard: React.FC<ReplyTimeSettingCardProps> = ({ config, onChange }) => {
  return (
    <div className="rounded-xl border border-white/10 bg-[#232632] p-5 space-y-4 font-sans text-slate-100">
      <div className="flex items-center justify-between">
        <div>
          <div className="flex items-center gap-2">
            <h4 className="text-xs font-bold text-white">Set team reply time</h4>
            <span className="rounded-full bg-emerald-500/20 px-2 py-0.5 text-[9px] font-bold text-emerald-400 border border-emerald-500/30">
              Unlocked
            </span>
          </div>
          <p className="text-[11px] text-slate-300 mt-0.5">
            Let customers know how quickly your team usually responds during office hours.
          </p>
        </div>
        <button
          type="button"
          onClick={() => onChange({ ...config, enabled: !config.enabled })}
          className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out ${
            config.enabled ? "bg-orange-500" : "bg-slate-700"
          }`}
        >
          <span
            className={`pointer-events-none inline-block h-4 w-4 transform rounded-full bg-white shadow ring-0 transition duration-200 ease-in-out ${
              config.enabled ? "translate-x-4" : "translate-x-0"
            }`}
          />
        </button>
      </div>

      {config.enabled && (
        <div className="space-y-3 pt-3 border-t border-white/10 animate-fade-in">
          <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-400">
            Expected Reply Time Notice
          </label>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            {[
              { id: "MINUTES", label: "In a few minutes", desc: "Typically replies in under 15m" },
              { id: "HOURLY", label: "In an hour", desc: "Typically replies within 1 hour" },
              { id: "DAILY", label: "In a day", desc: "Typically replies within 24 hours" },
            ].map((option) => {
              const active = config.expectedReplyTime === option.id;
              return (
                <div
                  key={option.id}
                  onClick={() => onChange({ ...config, expectedReplyTime: option.id as any })}
                  className={`cursor-pointer rounded-xl border p-3 transition text-left ${
                    active
                      ? "border-orange-500 bg-orange-500/10 text-white"
                      : "border-white/10 bg-[#161820] text-slate-400 hover:text-white"
                  }`}
                >
                  <div className="text-xs font-bold text-white">{option.label}</div>
                  <div className="text-[10px] text-slate-400 mt-1">{option.desc}</div>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
};
