"use client";

import { Button, DatePicker } from "antd";
import dayjs, { type Dayjs } from "dayjs";
import utc from "dayjs/plugin/utc";
import customParseFormat from "dayjs/plugin/customParseFormat";
import dayjsConfig from "@rc-component/picker/generate/dayjs";
import { useState } from "react";
import { resolveWorkspaceWallTime, toWorkspaceWallTime } from "@/utils/workspace-time";

dayjs.extend(utc);
dayjs.extend(customParseFormat);

const DISPLAY_FORMAT = "DD/MM/YYYY HH:mm:ss";
const WALL_FORMAT = "YYYY-MM-DDTHH:mm:ss";

// Keep the calendar fields independent of the browser's timezone. These Dayjs
// values carry wall-clock fields, not instants; resolve them only on selection.
const WallDatePicker = DatePicker.generatePicker<Dayjs>({
  ...dayjsConfig,
  getNow: () => dayjs.utc(),
  getFixedDate: (text) => dayjs.utc(text, "YYYY-M-D"),
  locale: {
    ...dayjsConfig.locale,
    parse: (_locale, text, formats) => {
      for (const format of formats) {
        const value = dayjs.utc(text, format, true);
        if (value.isValid()) return value;
      }
      return null;
    },
  },
});

interface WorkspaceSchedulePickerProps {
  id: string;
  value?: string | null;
  timeZone: string | null;
  disabled?: boolean;
  allowClear?: boolean;
  onChange: (instant: string | null) => void | Promise<void>;
  onPendingChange?: (pending: boolean) => void;
}

export function WorkspaceSchedulePicker({
  id, value, timeZone, disabled, allowClear = true, onChange, onPendingChange,
}: WorkspaceSchedulePickerProps) {
  const [draft, setDraft] = useState<{ wall: string; timeZone: string } | null>(null);
  const [committing, setCommitting] = useState(false);
  const [pickerNow, setPickerNow] = useState(() => new Date());
  const capturedZone = draft?.timeZone;
  const zoneChanged = Boolean(draft && capturedZone !== timeZone);
  const resolution = draft && !zoneChanged && timeZone
    ? resolveWorkspaceWallTime(draft.wall, timeZone)
    : null;
  const savedWall = value ? toWorkspaceWallTime(value, timeZone ?? "UTC") : null;
  const onScreen = draft?.wall ?? savedWall;
  const workspaceNow = timeZone ? toWorkspaceWallTime(pickerNow, timeZone) : null;
  const error = zoneChanged
    ? "The workspace time zone changed. Choose the time again or cancel this edit."
    : resolution?.kind === "gap"
      ? "This time is skipped when the clocks change. Choose another time."
      : resolution?.kind === "invalid"
        ? "Enter a valid date and time."
        : null;

  async function commit(instant: string | null) {
    setDraft(null);
    setCommitting(true);
    onPendingChange?.(true);
    try {
      await onChange(instant);
    } finally {
      onPendingChange?.(false);
      setCommitting(false);
    }
  }

  function select(date: Dayjs | null) {
    if (!timeZone) return;
    if (!date) {
      if (allowClear) void commit(null);
      return;
    }
    const wall = date.format(WALL_FORMAT);
    const result = resolveWorkspaceWallTime(wall, timeZone);
    if (result.kind === "exact") {
      void commit(result.instant);
    } else {
      setDraft({ wall, timeZone });
      onPendingChange?.(true);
    }
  }

  return (
    <div className="space-y-1.5">
      <WallDatePicker
        id={id}
        aria-describedby={`${id}-zone`}
        className="w-full"
        format={DISPLAY_FORMAT}
        showTime
        showNow={false}
        allowClear={allowClear}
        disabled={disabled || !timeZone || committing}
        status={error ? "error" : undefined}
        value={onScreen ? dayjs.utc(onScreen) : null}
        defaultPickerValue={workspaceNow ? dayjs.utc(workspaceNow) : undefined}
        onOpenChange={(open) => { if (open) setPickerNow(new Date()); }}
        onChange={select}
      />
      <p id={`${id}-zone`} className="text-xs text-slate-400">
        {timeZone
          ? `Workspace time: ${timeZone}`
          : value
            ? "Workspace time zone unavailable. The saved time is shown in UTC."
            : "Workspace time zone unavailable. Check General Settings."}
      </p>
      {error && <p role="alert" className="text-xs text-rose-300">{error}</p>}
      {resolution?.kind === "ambiguous" && timeZone && (
        <div role="group" aria-label="Choose which occurrence of this time" className="space-y-1.5">
          <p className="text-xs text-amber-300">This time occurs twice. Choose which one to use.</p>
          <div className="flex flex-wrap gap-2">
            {resolution.instants.map((instant, index) => {
              const offset = new Intl.DateTimeFormat("en-GB", { timeZone, timeZoneName: "shortOffset" })
                .formatToParts(new Date(instant)).find((part) => part.type === "timeZoneName")?.value;
              return (
                <Button key={instant} size="small" disabled={disabled || committing} onClick={() => void commit(instant)}>
                  {index === 0 ? "Earlier" : "Later"} ({offset})
                </Button>
              );
            })}
          </div>
        </div>
      )}
      {draft && (
        <Button
          size="small"
          type="link"
          className="px-0!"
          disabled={disabled || committing}
          onClick={() => { setDraft(null); onPendingChange?.(false); }}
        >
          Cancel time edit
        </Button>
      )}
    </div>
  );
}
