"use client";

import React from "react";

export interface OfficeHoursConfig {
  enabled: boolean;
  days: string[];
  startTime: string;
  endTime: string;
  timezone: string;
  outOfOfficeMessage: string;
}

interface OfficeHoursSettingCardProps {
  config: OfficeHoursConfig;
  onChange: (config: OfficeHoursConfig) => void;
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
  { value: "Asia/Ho_Chi_Minh", label: "Asia/Ho Chi Minh (GMT+7)" },
  { value: "America/New_York", label: "America/New York (EST)" },
  { value: "America/Los_Angeles", label: "America/Los Angeles (PST)" },
  { value: "Europe/London", label: "Europe/London (GMT)" },
  { value: "Asia/Tokyo", label: "Asia/Tokyo (JST)" },
  { value: "Australia/Sydney", label: "Australia/Sydney (AEST)" },
];

export const OfficeHoursSettingCard: React.FC<OfficeHoursSettingCardProps> = ({ config, onChange }) => {
  const toggleDay = (dayId: string) => {
    const updatedDays = config.days.includes(dayId)
      ? config.days.filter((d) => d !== dayId)
      : [...config.days, dayId];
    onChange({ ...config, days: updatedDays });
  };

  return (
    <div className="rounded-xl border border-white/10 bg-[#232632] p-5 space-y-4 font-sans text-slate-100 shadow-lg">
      {/* Header Row */}
      <div className="flex items-center justify-between">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <h4 className="text-xs font-bold text-white">Set team office hours</h4>
            <span className="rounded-full bg-emerald-500/20 px-2.5 py-0.5 text-[9px] font-bold text-emerald-400 border border-emerald-500/30">
              Unlocked
            </span>
          </div>
          <p className="text-[11px] text-slate-300 leading-relaxed">
            Specify working hours for this team inbox to set expectations for incoming messages.
          </p>
        </div>

        {/* Custom Toggle Switch */}
        <button
          type="button"
          onClick={() => onChange({ ...config, enabled: !config.enabled })}
          className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out ${
            config.enabled ? "bg-orange-500 shadow-md shadow-orange-500/30" : "bg-slate-700"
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
        <div className="space-y-4 pt-3 border-t border-white/10 animate-fade-in">
          {/* Weekday Selection */}
          <div className="space-y-2">
            <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-400">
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
                    className={`rounded-xl px-3 py-1.5 text-xs font-bold transition border ${
                      active
                        ? "border-orange-500 bg-orange-500/20 text-orange-400 shadow-sm"
                        : "border-white/10 bg-[#161820] text-slate-400 hover:bg-white/10 hover:text-white"
                    }`}
                  >
                    {day.label}
                  </button>
                );
              })}
            </div>
          </div>

          {/* Time Picker & Timezone Selectors (Dark Theme Customized) */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            {/* Start Time Select */}
            <div className="space-y-1.5">
              <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-400">
                Start Time
              </label>
              <div className="relative">
                <select
                  value={config.startTime}
                  onChange={(e) => onChange({ ...config, startTime: e.target.value })}
                  className="w-full appearance-none rounded-xl border border-white/10 bg-[#161820] pl-3 pr-8 py-2 text-xs font-bold text-white outline-none focus:border-orange-500 transition cursor-pointer"
                >
                  {TIME_OPTIONS.map((time) => (
                    <option key={time} value={time} className="bg-[#1e212b] text-slate-200 py-1">
                      {time}
                    </option>
                  ))}
                </select>
                <div className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-3.5 w-3.5">
                    <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                  </svg>
                </div>
              </div>
            </div>

            {/* End Time Select */}
            <div className="space-y-1.5">
              <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-400">
                End Time
              </label>
              <div className="relative">
                <select
                  value={config.endTime}
                  onChange={(e) => onChange({ ...config, endTime: e.target.value })}
                  className="w-full appearance-none rounded-xl border border-white/10 bg-[#161820] pl-3 pr-8 py-2 text-xs font-bold text-white outline-none focus:border-orange-500 transition cursor-pointer"
                >
                  {TIME_OPTIONS.map((time) => (
                    <option key={time} value={time} className="bg-[#1e212b] text-slate-200 py-1">
                      {time}
                    </option>
                  ))}
                </select>
                <div className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-3.5 w-3.5">
                    <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                  </svg>
                </div>
              </div>
            </div>

            {/* Timezone Select */}
            <div className="space-y-1.5">
              <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-400">
                Timezone
              </label>
              <div className="relative">
                <select
                  value={config.timezone}
                  onChange={(e) => onChange({ ...config, timezone: e.target.value })}
                  className="w-full appearance-none rounded-xl border border-white/10 bg-[#161820] pl-3 pr-8 py-2 text-xs font-bold text-white outline-none focus:border-orange-500 transition cursor-pointer"
                >
                  {TIMEZONE_OPTIONS.map((tz) => (
                    <option key={tz.value} value={tz.value} className="bg-[#1e212b] text-slate-200 py-1">
                      {tz.label}
                    </option>
                  ))}
                </select>
                <div className="pointer-events-none absolute right-2.5 top-1/2 -translate-y-1/2 text-slate-400">
                  <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-3.5 w-3.5">
                    <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                  </svg>
                </div>
              </div>
            </div>
          </div>

          {/* Out of Office Message Area */}
          <div className="space-y-1.5">
            <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-400">
              Out-of-office Auto Reply Message
            </label>
            <textarea
              rows={2}
              value={config.outOfOfficeMessage}
              onChange={(e) => onChange({ ...config, outOfOfficeMessage: e.target.value })}
              placeholder="We are currently away. We will respond during business hours..."
              className="w-full rounded-xl border border-white/10 bg-[#161820] p-3 text-xs text-white placeholder-slate-500 outline-none focus:border-orange-500 transition leading-relaxed"
            />
          </div>
        </div>
      )}
    </div>
  );
};
