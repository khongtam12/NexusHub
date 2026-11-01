"use client";

import { useState, type ReactNode } from "react";
import { Card, Segmented, Statistic, Table, Tooltip as AntTooltip } from "antd";
import { ArrowDownRight, ArrowUpRight, Minus } from "lucide-react";
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  LabelList,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
  type TooltipContentProps,
} from "recharts";
import type { ReportVolumeDay } from "@/services/report.service";
import { formatCount } from "./report-format";

export const SERIES_NEW = "#3987e5";
export const SERIES_RESOLVED = "#d95926";
const GRID = "rgba(255,255,255,0.06)";
const AXIS = "#383835";
const MUTED = "#898781";
const GOOD = "#0ca30c";
const HEAT_EMPTY = "rgba(255,255,255,0.04)";
const HEAT_RAMP = ["#104281", "#184f95", "#1c5cab", "#256abf", "#2a78d6", "#3987e5", "#5598e7", "#86b6ef"];
const WEEKDAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

const AXIS_TICK = { fill: MUTED, fontSize: 11 };

function shortDate(date: string): string {
  const [, month, day] = date.split("-");
  return `${Number(day)}/${Number(month)}`;
}

export function ReportCard({
  title,
  description,
  extra,
  children,
}: {
  title: string;
  description?: string;
  extra?: ReactNode;
  children: ReactNode;
}) {
  return (
    <Card
      title={
        <div className="py-1">
          <div className="text-sm font-semibold text-white">{title}</div>
          {description && <div className="mt-0.5 text-xs font-normal text-slate-500">{description}</div>}
        </div>
      }
      extra={extra}
      styles={{ body: { paddingTop: 16 } }}
    >
      {children}
    </Card>
  );
}

export function ViewToggle({ value, onChange }: { value: "chart" | "table"; onChange: (v: "chart" | "table") => void }) {
  return (
    <Segmented
      size="small"
      value={value}
      onChange={(v) => onChange(v as "chart" | "table")}
      options={[
        { label: "Chart", value: "chart" },
        { label: "Table", value: "table" },
      ]}
    />
  );
}

export type Delta = { current: number; previous: number; upIsGood?: boolean };

function DeltaLine({ delta }: { delta: Delta }) {
  const { current, previous, upIsGood } = delta;
  if (previous === 0) {
    return <span className="text-slate-500">{current === 0 ? "No change" : "No data last period"}</span>;
  }
  const change = Math.round(((current - previous) / previous) * 100);
  if (change === 0) {
    return (
      <span className="flex items-center gap-1 text-slate-400">
        <Minus size={12} /> 0% vs previous period
      </span>
    );
  }
  const up = change > 0;
  const color = upIsGood === undefined ? "#c3c2b7" : up === upIsGood ? GOOD : "#c3c2b7";
  const Icon = up ? ArrowUpRight : ArrowDownRight;
  return (
    <span className="flex items-center gap-1">
      <span className="flex items-center gap-0.5 font-medium" style={{ color }}>
        <Icon size={13} />
        {up ? "+" : ""}
        {change}%
      </span>
      <span className="text-slate-500">vs previous period</span>
    </span>
  );
}

export function KpiCard({
  title,
  value,
  suffix,
  delta,
  detail,
  trend,
  trendColor,
}: {
  title: string;
  value: number | string;
  suffix?: string;
  delta?: Delta;
  detail?: ReactNode;
  trend?: number[];
  trendColor?: string;
}) {
  return (
    <Card styles={{ body: { padding: 20 } }}>
      <Statistic
        title={<span className="text-xs text-slate-400">{title}</span>}
        value={value}
        suffix={suffix}
        formatter={(v) => (typeof v === "number" ? formatCount(v) : v)}
        styles={{ content: { color: "#f0efec", fontWeight: 600, fontSize: 28 } }}
      />
      <div className="mt-2 min-h-[18px] text-xs">{delta ? <DeltaLine delta={delta} /> : detail}</div>
      {trend && trend.length > 1 && (
        <div className="mt-3 h-10" aria-hidden>
          <ResponsiveContainer width="100%" height="100%">
            <AreaChart data={trend.map((v, i) => ({ i, v }))} margin={{ top: 2, right: 0, bottom: 0, left: 0 }}>
              <Area
                type="monotone"
                dataKey="v"
                stroke={trendColor || SERIES_NEW}
                strokeWidth={2}
                fill={trendColor || SERIES_NEW}
                fillOpacity={0.1}
                isAnimationActive={false}
              />
            </AreaChart>
          </ResponsiveContainer>
        </div>
      )}
    </Card>
  );
}

function VolumeTooltip({ active, payload, label }: TooltipContentProps) {
  if (!active || !payload || payload.length === 0) return null;
  return (
    <div className="rounded-xl border border-white/10 bg-[#1a1d24] px-3 py-2 text-xs shadow-lg">
      <div className="mb-1 text-slate-400">{String(label)}</div>
      {payload.map((entry) => (
        <div key={String(entry.dataKey)} className="flex items-center gap-2">
          <span className="inline-block h-0.5 w-3 rounded" style={{ backgroundColor: entry.color }} />
          <span className="font-semibold text-white">{formatCount(Number(entry.value))}</span>
          <span className="text-slate-400">{entry.name}</span>
        </div>
      ))}
    </div>
  );
}

function LegendKey({ color, label }: { color: string; label: string }) {
  return (
    <span className="flex items-center gap-1.5 text-xs text-slate-400">
      <span className="inline-block h-2.5 w-2.5 rounded-[3px]" style={{ backgroundColor: color }} />
      {label}
    </span>
  );
}

export function VolumeChart({ days, view }: { days: ReportVolumeDay[]; view: "chart" | "table" }) {
  if (view === "table") {
    return (
      <Table
        size="small"
        rowKey="date"
        pagination={days.length > 14 ? { pageSize: 14, size: "small" } : false}
        dataSource={days}
        columns={[
          { title: "Date", dataIndex: "date", key: "date" },
          { title: "New", dataIndex: "newConversations", key: "new", align: "right" },
          { title: "Resolved", dataIndex: "resolvedConversations", key: "resolved", align: "right" },
        ]}
      />
    );
  }

  return (
    <div>
      <div className="mb-3 flex items-center gap-4">
        <LegendKey color={SERIES_NEW} label="New" />
        <LegendKey color={SERIES_RESOLVED} label="Resolved" />
      </div>
      <div className="h-[260px] w-full">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={days} margin={{ top: 8, right: 8, bottom: 0, left: -12 }} barGap={2} barCategoryGap="25%">
            <CartesianGrid vertical={false} stroke={GRID} />
            <XAxis
              dataKey="date"
              tickFormatter={shortDate}
              tick={AXIS_TICK}
              axisLine={{ stroke: AXIS }}
              tickLine={false}
              minTickGap={16}
            />
            <YAxis
              allowDecimals={false}
              tickFormatter={(v: number) => formatCount(v)}
              tick={AXIS_TICK}
              axisLine={false}
              tickLine={false}
              width={44}
            />
            <Tooltip content={VolumeTooltip} cursor={{ fill: "rgba(255,255,255,0.04)" }} />
            <Bar
              dataKey="newConversations"
              name="New"
              fill={SERIES_NEW}
              radius={[4, 4, 0, 0]}
              maxBarSize={24}
              isAnimationActive={false}
            />
            <Bar
              dataKey="resolvedConversations"
              name="Resolved"
              fill={SERIES_RESOLVED}
              radius={[4, 4, 0, 0]}
              maxBarSize={24}
              isAnimationActive={false}
            />
          </BarChart>
        </ResponsiveContainer>
      </div>
    </div>
  );
}

export function RankedBarChart({ rows }: { rows: { label: string; value: number }[] }) {
  const height = Math.max(120, rows.length * 40);
  return (
    <div style={{ height }} className="w-full">
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={rows} layout="vertical" margin={{ top: 0, right: 40, bottom: 0, left: 0 }}>
          <XAxis type="number" hide allowDecimals={false} />
          <YAxis
            type="category"
            dataKey="label"
            width={170}
            tick={{ fill: "#c3c2b7", fontSize: 12 }}
            axisLine={false}
            tickLine={false}
          />
          <Tooltip
            cursor={{ fill: "rgba(255,255,255,0.04)" }}
            content={({ active, payload }: TooltipContentProps) =>
              active && payload && payload.length > 0 ? (
                <div className="rounded-xl border border-white/10 bg-[#1a1d24] px-3 py-2 text-xs shadow-lg">
                  <span className="font-semibold text-white">{formatCount(Number(payload[0].value))}</span>
                  <span className="ml-1.5 text-slate-400">{String(payload[0].payload.label)}</span>
                </div>
              ) : null
            }
          />
          <Bar dataKey="value" fill={SERIES_NEW} radius={[0, 4, 4, 0]} maxBarSize={18} isAnimationActive={false}>
            <LabelList
              dataKey="value"
              position="right"
              fill="#f0efec"
              fontSize={12}
              formatter={(v: unknown) => formatCount(Number(v))}
            />
          </Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}

function heatColor(value: number, max: number): string {
  if (value <= 0 || max <= 0) return HEAT_EMPTY;
  const index = Math.floor((value / max) * (HEAT_RAMP.length - 1) + 0.0001);
  return HEAT_RAMP[Math.min(HEAT_RAMP.length - 1, Math.max(0, index))];
}

export function BusyHoursHeatmap({ matrix, view }: { matrix: number[][]; view: "chart" | "table" }) {
  const [hovered, setHovered] = useState<string | null>(null);
  const max = Math.max(0, ...matrix.flat());

  if (view === "table") {
    const rows = WEEKDAYS.map((weekday, day) => ({
      key: weekday,
      weekday,
      ...Object.fromEntries((matrix[day] || []).map((count, hour) => [`h${hour}`, count])),
    }));
    return (
      <Table
        size="small"
        rowKey="key"
        pagination={false}
        scroll={{ x: true }}
        dataSource={rows}
        columns={[
          { title: "Day", dataIndex: "weekday", key: "weekday", fixed: "left" },
          ...Array.from({ length: 24 }, (_, hour) => ({
            title: String(hour),
            dataIndex: `h${hour}`,
            key: `h${hour}`,
            align: "right" as const,
          })),
        ]}
      />
    );
  }

  return (
    <div>
      <div className="overflow-x-auto">
        <div className="grid min-w-[620px] grid-cols-[40px_repeat(24,minmax(0,1fr))] gap-[2px]">
          {WEEKDAYS.map((weekday, day) => (
            <div key={weekday} className="contents">
              <div className="flex items-center text-[11px] text-slate-500">{weekday}</div>
              {Array.from({ length: 24 }, (_, hour) => {
                const value = matrix[day]?.[hour] ?? 0;
                const id = `${day}-${hour}`;
                return (
                  <AntTooltip
                    key={hour}
                    mouseEnterDelay={0}
                    title={`${weekday} ${String(hour).padStart(2, "0")}:00 - ${formatCount(value)} new`}
                  >
                    <div
                      className="h-7 rounded-[3px] transition-[outline]"
                      style={{
                        backgroundColor: heatColor(value, max),
                        outline: hovered === id ? "1px solid rgba(255,255,255,0.7)" : undefined,
                      }}
                      onMouseEnter={() => setHovered(id)}
                      onMouseLeave={() => setHovered(null)}
                    />
                  </AntTooltip>
                );
              })}
            </div>
          ))}
          <div />
          {Array.from({ length: 24 }, (_, hour) => (
            <div key={hour} className="pt-1 text-center text-[10px] text-slate-500">
              {hour % 3 === 0 ? hour : ""}
            </div>
          ))}
        </div>
      </div>
      <div className="mt-3 flex items-center justify-end gap-2 text-xs text-slate-400">
        Fewer
        <span className="flex gap-[2px]">
          {HEAT_RAMP.map((color) => (
            <span key={color} className="inline-block h-2.5 w-4 rounded-[2px]" style={{ backgroundColor: color }} />
          ))}
        </span>
        More
      </div>
    </div>
  );
}
