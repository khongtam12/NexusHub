"use client";

import { useState } from "react";
import {
  BookOpen,
  Plus,
  FileText,
  Search,
  AlertTriangle,
  ExternalLink,
  ChevronDown,
  CircleHelp,
} from "lucide-react";

interface KnowledgeViewProps {
  sources: Array<{
    name: string;
    type: string;
    updated: string;
    chunks: number;
    status: "Ready" | "Syncing" | "Warning" | string;
    cited: string;
  }>;
  readySourceCount: number;
  citationCoverage: number;
  gapCount: number;
  gapRows: Array<{ topic: string; impact: string; queries: number }>;
  dataLoadFailed?: boolean;
}

export function KnowledgeView({
  sources,
  readySourceCount,
  citationCoverage,
  gapCount,
  gapRows,
  dataLoadFailed,
}: KnowledgeViewProps) {
  const [searchTerm, setSearchTerm] = useState("");
  const [statusFilter, setStatusFilter] = useState<string>("ALL");

  const filteredSources = sources.filter((s) => {
    const matchSearch =
      s.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
      s.type.toLowerCase().includes(searchTerm.toLowerCase());
    if (statusFilter === "ALL") return matchSearch;
    return matchSearch && (s.status === statusFilter || (statusFilter === "READY" && s.status === "Ready"));
  });

  return (
    <div className="space-y-5 p-5 sm:p-7 max-w-7xl font-sans text-slate-300">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/8 pb-5 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <div className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-300">
            Knowledge Readiness
          </div>
          <h1 className="mt-2 text-2xl font-semibold tracking-tight text-white">
            Agent Knowledge Sources
          </h1>
          <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-400">
            Monitor ground-truth source quality and detected knowledge gaps. The agent relies exclusively on verified documents.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <a
            href="/dashboard/knowledge"
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/5 px-3.5 py-2 text-sm font-medium text-slate-200 transition hover:bg-white/10"
          >
            <span>Knowledge Hub</span>
            <ExternalLink className="h-3.5 w-3.5" />
          </a>
          <button className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-500 px-4 py-2 text-sm font-semibold text-white transition hover:bg-indigo-400 cursor-pointer shadow-sm">
            <Plus className="h-4 w-4" />
            <span>Add Source</span>
          </button>
        </div>
      </div>

      {dataLoadFailed && (
        <div className="flex items-center gap-2 rounded-xl border border-amber-400/20 bg-amber-400/5 px-4 py-3 text-sm text-amber-100">
          <AlertTriangle className="h-4 w-4 text-amber-300 shrink-0" />
          <span>Realtime knowledge backend unreachable. Displaying cached demonstration metrics.</span>
        </div>
      )}

      {/* Metric Cards */}
      <div className="grid gap-4 sm:grid-cols-3">
        <div className="rounded-2xl border border-white/8 bg-[#11141b] p-5">
          <div className="text-xs font-medium uppercase tracking-wide text-slate-500">Ready Sources</div>
          <div className="mt-2 text-2xl font-semibold text-white">
            {readySourceCount} <span className="text-sm font-normal text-slate-500">/ {sources.length} sources</span>
          </div>
          <div className="mt-3 text-xs text-emerald-300">Indexed and ready for grounding</div>
        </div>

        <div className="rounded-2xl border border-white/8 bg-[#11141b] p-5">
          <div className="text-xs font-medium uppercase tracking-wide text-slate-500">Citation Groundedness</div>
          <div className="mt-2 text-2xl font-semibold text-white">{citationCoverage}%</div>
          <div className="mt-3 text-xs text-slate-500">Responses backed by primary reference</div>
        </div>

        <div className="rounded-2xl border border-white/8 bg-[#11141b] p-5">
          <div className="text-xs font-medium uppercase tracking-wide text-slate-500">Knowledge Gaps</div>
          <div className="mt-2 text-2xl font-semibold text-white">{gapCount}</div>
          <div className="mt-3 text-xs text-amber-300">Missing content topics detected</div>
        </div>
      </div>

      {/* Sources Table */}
      <section className="overflow-hidden rounded-2xl border border-white/8 bg-[#11141b]">
        <div className="flex flex-col gap-3 border-b border-white/8 p-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-center gap-2">
            <FileText className="h-4 w-4 text-indigo-300" />
            <h2 className="text-sm font-semibold text-white">Connected Sources</h2>
            <span className="text-xs text-slate-500">({filteredSources.length})</span>
          </div>

          <div className="flex gap-2">
            <div className="flex items-center gap-2 rounded-lg border border-white/10 bg-black/10 px-3 py-1.5 text-xs text-slate-400">
              <Search className="h-3.5 w-3.5" />
              <input
                type="text"
                placeholder="Search sources..."
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                className="w-36 sm:w-44 bg-transparent text-xs text-white placeholder-slate-500 outline-none"
              />
            </div>

            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              aria-label="Filter status"
              className="rounded-lg border border-white/10 bg-[#161922] px-3 py-1.5 text-xs text-slate-300 outline-none cursor-pointer"
            >
              <option value="ALL">All statuses</option>
              <option value="READY">Ready</option>
              <option value="Syncing">Syncing</option>
              <option value="Warning">Warning</option>
            </select>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-180 text-left text-sm">
            <thead className="bg-white/2.5 text-xs text-slate-500">
              <tr>
                <th className="px-5 py-3 font-medium">Source</th>
                <th className="px-4 py-3 font-medium">Last Synced</th>
                <th className="px-4 py-3 font-medium">Pending Chunks</th>
                <th className="px-4 py-3 font-medium">Status</th>
                <th className="px-4 py-3 font-medium">Usage</th>
                <th className="px-5 py-3 text-right" />
              </tr>
            </thead>
            <tbody className="divide-y divide-white/8">
              {filteredSources.map((source) => (
                <tr key={source.name} className="hover:bg-white/2.5 transition">
                  <td className="px-5 py-4">
                    <div className="font-medium text-slate-200">{source.name}</div>
                    <div className="mt-1 text-xs text-slate-500">{source.type}</div>
                  </td>
                  <td className="px-4 py-4 text-slate-400">{source.updated}</td>
                  <td className="px-4 py-4 text-slate-400 font-mono">{source.chunks}</td>
                  <td className="px-4 py-4">
                    <span
                      className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium ${
                        source.status === "Ready"
                          ? "border-emerald-400/20 bg-emerald-400/10 text-emerald-300"
                          : source.status === "Warning"
                          ? "border-rose-400/20 bg-rose-400/10 text-rose-300"
                          : "border-amber-400/20 bg-amber-400/10 text-amber-200"
                      }`}
                    >
                      {source.status}
                    </span>
                  </td>
                  <td className="px-4 py-4 text-slate-400">{source.cited}</td>
                  <td className="px-5 py-4 text-right">
                    <button className="text-xs font-medium text-indigo-300 hover:text-indigo-200 cursor-pointer">
                      Details →
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {/* Knowledge Gaps Section */}
      <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5">
        <div className="flex items-start justify-between gap-4">
          <div>
            <div className="flex items-center gap-2 text-sm font-semibold text-white">
              <CircleHelp className="h-4 w-4 text-amber-300" />
              <span>Unanswered Query Gaps</span>
            </div>
            <p className="mt-1 text-xs leading-5 text-slate-500">
              Customer queries where the model did not find reliable primary references.
            </p>
          </div>
          <button className="text-xs font-medium text-indigo-300 hover:text-indigo-200 cursor-pointer">
            View all gaps
          </button>
        </div>

        <div className="mt-4 grid gap-3 md:grid-cols-3">
          {gapRows.map((gap) => (
            <div
              key={gap.topic}
              className="rounded-xl border border-white/8 bg-black/10 p-4 flex flex-col justify-between"
            >
              <div>
                <span className="inline-flex items-center rounded-full border border-amber-400/20 bg-amber-400/10 px-2.5 py-0.5 text-xs font-medium text-amber-200">
                  {gap.impact}
                </span>
                <div className="mt-3 text-sm font-medium text-slate-200">{gap.topic}</div>
                <div className="mt-1 text-xs text-slate-500">{gap.queries} recorded sample queries</div>
              </div>

              <button className="mt-3 text-xs font-medium text-indigo-300 hover:text-indigo-200 text-left cursor-pointer">
                Draft article →
              </button>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
}
