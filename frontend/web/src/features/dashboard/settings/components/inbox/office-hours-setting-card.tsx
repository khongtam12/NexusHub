"use client";

import React from "react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";

export interface OfficeHoursConfig {
  enabled: boolean;
  days: string[];
  startTime: string;
  endTime: string;
  timezone: string;
  awayMessageEnabled: boolean;
  awayMessage: string;
}

export const AWAY_MESSAGE_MAX_LENGTH = 1000;
export const DEFAULT_AWAY_MESSAGE =
  "Thanks for reaching out. We're currently outside working hours and will reply as soon as we're back.";

interface OfficeHoursSettingCardProps {
  config: OfficeHoursConfig;
  onChange: (config: OfficeHoursConfig) => void;
  title?: string;
  disabled?: boolean;
}

const WEEKDAYS = [
  { id: "MON", label: "Mon" },
  { id: "TUE", label: "Tue" },
  { id: "WED", label: "Wed" },
  { id: "THU", label: "Thu" },
  { id: "FRI", label: "Fri" },
  { id: "SAT", label: "Sat" },
  { id: "SUN", label: "Sun" },
];

const TIME_OPTIONS = [
  "06:00 AM", "06:30 AM", "07:00 AM", "07:30 AM", "08:00 AM", "08:30 AM",
  "09:00 AM", "09:30 AM", "10:00 AM", "10:30 AM", "11:00 AM", "11:30 AM",
  "12:00 PM", "12:30 PM", "01:00 PM", "01:30 PM", "02:00 PM", "02:30 PM",
  "03:00 PM", "03:30 PM", "04:00 PM", "04:30 PM", "05:00 PM", "05:30 PM",
  "06:00 PM", "06:30 PM", "07:00 PM", "07:30 PM", "08:00 PM", "08:30 PM",
  "09:00 PM", "09:30 PM", "10:00 PM", "10:30 PM", "11:00 PM", "11:30 PM",
];

const TIMEZONE_OPTIONS = [
  { value: "UTC", label: "UTC" },
  { value: "Asia/Ho_Chi_Minh", label: "Ho Chi Minh City" },
  { value: "America/New_York", label: "New York" },
  { value: "America/Los_Angeles", label: "Los Angeles" },
  { value: "Europe/London", label: "London" },
  { value: "Asia/Tokyo", label: "Tokyo" },
  { value: "Australia/Sydney", label: "Sydney" },
];

export const OfficeHoursSettingCard: React.FC<OfficeHoursSettingCardProps> = ({
  config,
  onChange,
  title = "Set team office hours",
  disabled = false,
}) => {
  const {
    entitlements,
    hasFeature,
    loading: planLoading,
    error: planError,
    refresh: refreshPlan,
  } = useSubscriptionEntitlements();
  const planUnverified = !planLoading && (Boolean(planError) || !entitlements);
  const planHasOfficeHours = planLoading || planUnverified || hasFeature("OFFICE_HOURS");
  const isPausedByPlan = !planUnverified && config.enabled && !planHasOfficeHours;
  const effectiveDisabled =
    disabled || planLoading || !planHasOfficeHours || planUnverified;

  const toggleDay = (dayId: string) => {
    const updatedDays = config.days.includes(dayId)
      ? config.days.filter((d) => d !== dayId)
      : [...config.days, dayId];
    onChange({ ...config, days: updatedDays });
  };

  return (
    <div className="space-y-3">
      {planUnverified && (
        <div className="flex items-center justify-between gap-2 rounded-xl border border-white/10 bg-white/[0.04] px-4 py-2.5 text-xs text-slate-300">
          <span>Unable to verify plan access for office hours right now.</span>
          <button
            type="button"
            onClick={() => void refreshPlan()}
            className="shrink-0 rounded-md border border-white/15 bg-white/5 px-2.5 py-1 text-[11px] font-medium text-white transition hover:bg-white/10 cursor-pointer"
          >
            Retry
          </button>
        </div>
      )}
      <fieldset
        disabled={effectiveDisabled}
      className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-5 text-slate-100 shadow-sm transition duration-150 disabled:opacity-60"
    >
      {/* Header Row */}
      <div className="flex items-center justify-between gap-4">
        <div className="space-y-1">
          <div className="flex items-center gap-2.5">
            <h3 className="text-sm font-bold text-white tracking-tight">{title}</h3>
            {isPausedByPlan ? (
              <span className="inline-flex items-center gap-1 rounded-full bg-amber-500/15 border border-amber-500/35 px-2 py-0.5 text-[10px] font-semibold text-amber-200">
                Paused — Requires Advanced
              </span>
            ) : config.enabled ? (
              <span className="inline-flex items-center gap-1 rounded-full bg-emerald-500/10 border border-emerald-500/20 px-2 py-0.5 text-[10px] font-semibold text-emerald-400">
                <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                Active
              </span>
            ) : (
              <span className="inline-flex items-center rounded-full bg-slate-500/10 border border-white/5 px-2 py-0.5 text-[10px] font-medium text-slate-400">
                Disabled
              </span>
            )}
          </div>
          <p className="text-xs text-slate-400 leading-relaxed">
            {isPausedByPlan
              ? "Your saved office hours schedule is preserved, but out-of-hours evaluation and away replies are paused on your current plan."
              : "Specify working days and business hours for this team inbox."}
          </p>
        </div>

        {/* Custom iOS Toggle Switch */}
        <button
          type="button"
          role="switch"
          aria-checked={config.enabled}
          onClick={() => onChange({ ...config, enabled: !config.enabled })}
          className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${
            config.enabled ? "bg-indigo-600 shadow-sm shadow-indigo-600/30" : "bg-slate-700/60"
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
        <div className="space-y-4 pt-4 border-t border-white/5 animate-fade-in">
          {/* Weekday Selection */}
          <div className="space-y-2">
            <label className="block text-xs font-semibold text-slate-300">
              Working Days
            </label>
            <div className="flex flex-wrap gap-1.5">
              {WEEKDAYS.map((day) => {
                const active = config.days.includes(day.id);
                return (
                  <button
                    key={day.id}
                    type="button"
                    onClick={() => toggleDay(day.id)}
                    className={`rounded-xl px-3 py-1.5 text-xs font-semibold transition border ${
                      active
                        ? "border-indigo-500/50 bg-indigo-600 text-white shadow-sm"
                        : "border-white/5 bg-[#0d0e12] text-slate-400 hover:bg-white/5 hover:text-slate-200 hover:border-white/10"
                    }`}
                  >
                    {day.label}
                  </button>
                );
              })}
            </div>
          </div>

          {/* Time Picker & Timezone Selectors */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3.5 pt-1">
            {/* Start Time Select */}
            <div className="space-y-1.5">
              <label className="block text-xs font-semibold text-slate-300">
                Start Time
              </label>
              <div className="relative">
                <select
                  value={config.startTime}
                  onChange={(e) => onChange({ ...config, startTime: e.target.value })}
                  className="w-full appearance-none rounded-xl border border-white/10 bg-[#0d0e12] pl-3.5 pr-8 py-2 text-xs font-medium text-white outline-none focus:border-indigo-500/60 transition cursor-pointer"
                >
                  {TIME_OPTIONS.map((time) => (
                    <option key={time} value={time} className="bg-[#14161f] text-slate-200 py-1">
                      {time}
                    </option>
                  ))}
                </select>
                <div className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
                    <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                  </svg>
                </div>
              </div>
            </div>

            {/* End Time Select */}
            <div className="space-y-1.5">
              <label className="block text-xs font-semibold text-slate-300">
                End Time
              </label>
              <div className="relative">
                <select
                  value={config.endTime}
                  onChange={(e) => onChange({ ...config, endTime: e.target.value })}
                  className="w-full appearance-none rounded-xl border border-white/10 bg-[#0d0e12] pl-3.5 pr-8 py-2 text-xs font-medium text-white outline-none focus:border-indigo-500/60 transition cursor-pointer"
                >
                  {TIME_OPTIONS.map((time) => (
                    <option key={time} value={time} className="bg-[#14161f] text-slate-200 py-1">
                      {time}
                    </option>
                  ))}
                </select>
                <div className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
                    <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                  </svg>
                </div>
              </div>
            </div>

            {/* Timezone Select */}
            <div className="space-y-1.5">
              <label className="block text-xs font-semibold text-slate-300">
                Timezone
              </label>
              <div className="relative">
                <select
                  value={config.timezone}
                  onChange={(e) => onChange({ ...config, timezone: e.target.value })}
                  className="w-full appearance-none rounded-xl border border-white/10 bg-[#0d0e12] pl-3.5 pr-8 py-2 text-xs font-medium text-white outline-none focus:border-indigo-500/60 transition cursor-pointer"
                >
                  {!config.timezone && <option value="" disabled>Select a time zone</option>}
                  {config.timezone && !TIMEZONE_OPTIONS.some((item) => item.value === config.timezone) && (
                    <option value={config.timezone}>{config.timezone}</option>
                  )}
                  {TIMEZONE_OPTIONS.map((tz) => (
                    <option key={tz.value} value={tz.value} className="bg-[#14161f] text-slate-200 py-1">
                      {tz.label}
                    </option>
                  ))}
                </select>
                <div className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
                    <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                  </svg>
                </div>
              </div>
            </div>
          </div>

          <div className="space-y-3 pt-4 border-t border-white/5">
            <div className="flex items-center justify-between gap-4">
              <div className="space-y-1">
                <span className="block text-xs font-semibold text-slate-300">Away message for chat</span>
                <p className="text-xs text-slate-400 leading-relaxed">
                  When a teammate should take over a Web Widget, Telegram or Facebook conversation outside these
                  hours, the customer gets this message. Sent at most once every 12 hours per conversation.
                </p>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={config.awayMessageEnabled}
                aria-label="Send away message for chat"
                onClick={() => onChange({ ...config, awayMessageEnabled: !config.awayMessageEnabled })}
                className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${
                  config.awayMessageEnabled ? "bg-indigo-600 shadow-sm shadow-indigo-600/30" : "bg-slate-700/60"
                }`}
              >
                <span
                  className={`pointer-events-none inline-block h-4 w-4 transform rounded-full bg-white shadow ring-0 transition duration-200 ease-in-out ${
                    config.awayMessageEnabled ? "translate-x-4" : "translate-x-0"
                  }`}
                />
              </button>
            </div>
            {config.awayMessageEnabled && (
              <div className="space-y-1.5">
                <textarea
                  value={config.awayMessage}
                  onChange={(e) => onChange({ ...config, awayMessage: e.target.value })}
                  maxLength={AWAY_MESSAGE_MAX_LENGTH}
                  rows={3}
                  placeholder={DEFAULT_AWAY_MESSAGE}
                  className="w-full resize-y rounded-xl border border-white/10 bg-[#0d0e12] px-3.5 py-2.5 text-xs text-white outline-none focus:border-indigo-500/60 transition placeholder:text-slate-500"
                />
                <p className="text-[11px] text-slate-500 text-right">
                  {config.awayMessage.length}/{AWAY_MESSAGE_MAX_LENGTH}
                </p>
              </div>
            )}
          </div>
        </div>
      )}
      </fieldset>
    </div>
  );
};
