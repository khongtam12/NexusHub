"use client";

import { useState } from "react";
import {
  Plus,
  FileText,
  Search,
  AlertTriangle,
  ExternalLink,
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
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#1f212e] pb-5 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            Knowledge Readiness
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Agent Knowledge Sources
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm leading-relaxed text-[#B5BBC5]">
            Monitor ground-truth source quality and detected knowledge gaps. The agent relies exclusively on verified documents.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <a
            href="/dashboard/knowledge"
            className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-[#1f212e] bg-[#12131a] px-3.5 text-xs font-medium text-[#F5F6F8] transition hover:bg-[#181a24]"
          >
            <span>Knowledge Hub</span>
            <ExternalLink className="h-3.5 w-3.5 text-[#8B93A1]" />
          </a>
          <button className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#090a0d] transition hover:bg-[#EBF1F7] cursor-pointer shadow-xs active:scale-98">
            <Plus className="h-3.5 w-3.5" />
            <span>Add Source</span>
          </button>
        </div>
      </div>

      {dataLoadFailed && (
        <div className="flex items-center gap-2.5 rounded-lg border border-amber-500/30 bg-amber-500/10 px-4 py-3 text-xs text-amber-300">
          <AlertTriangle className="h-4 w-4 text-amber-400 shrink-0" />
          <span>Realtime knowledge backend unreachable. Displaying cached demonstration metrics.</span>
        </div>
      )}

      {/* Metric Cards */}
      <div className="grid gap-4 sm:grid-cols-3">
        <div className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs">
          <div className="text-xs font-medium text-[#8B93A1]">Ready Sources</div>
          <div className="mt-2 text-2xl font-bold text-[#F5F6F8]">
            {readySourceCount} <span className="text-xs font-normal text-[#8B93A1]">/ {sources.length} sources</span>
          </div>
          <div className="mt-2 text-xs text-emerald-400 font-medium">Indexed and ready for grounding</div>
        </div>

        <div className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs">
          <div className="text-xs font-medium text-[#8B93A1]">Citation Groundedness</div>
          <div className="mt-2 text-2xl font-bold text-[#F5F6F8]">{citationCoverage}%</div>
          <div className="mt-2 text-xs text-[#8B93A1]">Responses backed by primary reference</div>
        </div>

        <div className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs">
          <div className="text-xs font-medium text-[#8B93A1]">Knowledge Gaps</div>
          <div className="mt-2 text-2xl font-bold text-[#F5F6F8]">{gapCount}</div>
          <div className="mt-2 text-xs text-amber-400 font-medium">Missing content topics detected</div>
        </div>
      </div>

      {/* Sources Table */}
      <section className="overflow-hidden rounded-xl border border-[#1f212e] bg-[#12131a] shadow-xs">
        <div className="flex flex-col gap-3 border-b border-[#1f212e] p-4 sm:flex-row sm:items-center sm:justify-between bg-[#12131a]">
          <div className="flex items-center gap-2">
            <FileText className="h-4 w-4 text-[#DCE6F2]" />
            <h2 className="text-sm font-semibold text-[#F5F6F8]">Connected Sources</h2>
            <span className="text-xs text-[#8B93A1]">({filteredSources.length})</span>
          </div>

          <div className="flex gap-2">
            <div className="flex h-9 items-center gap-2 rounded-lg border border-[#1f212e] bg-[#0d0e12] px-3 text-xs text-[#B5BBC5]">
              <Search className="h-3.5 w-3.5 text-[#8B93A1]" />
              <input
                type="text"
                placeholder="Search sources..."
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                className="w-36 sm:w-44 bg-transparent text-xs text-[#F5F6F8] placeholder-[#8B93A1] outline-none"
              />
            </div>

            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              aria-label="Filter status"
              className="h-9 rounded-lg border border-[#1f212e] bg-[#0d0e12] px-3 text-xs text-[#F5F6F8] outline-none cursor-pointer"
            >
              <option value="ALL">All statuses</option>
              <option value="READY">Ready</option>
              <option value="Syncing">Syncing</option>
              <option value="Warning">Warning</option>
            </select>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-180 text-left text-xs sm:text-sm">
            <thead className="bg-[#0d0e12] text-xs font-semibold text-[#8B93A1] border-b border-[#1f212e]">
              <tr>
                <th className="px-5 py-3">Source</th>
                <th className="px-4 py-3">Last Synced</th>
                <th className="px-4 py-3">Pending Chunks</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Usage</th>
                <th className="px-5 py-3 text-right" />
              </tr>
            </thead>
            <tbody className="divide-y divide-[#1f212e]/60">
              {filteredSources.map((source) => (
                <tr key={source.name} className="hover:bg-[#181a24]/50 transition">
                  <td className="px-5 py-3.5">
                    <div className="font-semibold text-[#F5F6F8] text-xs sm:text-sm">{source.name}</div>
                    <div className="mt-0.5 text-xs text-[#8B93A1]">{source.type}</div>
                  </td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] text-xs">{source.updated}</td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] font-mono text-xs">{source.chunks}</td>
                  <td className="px-4 py-3.5">
                    <span
                      className={`inline-flex items-center rounded-lg border px-2.5 py-0.5 text-xs font-semibold ${
                        source.status === "Ready"
                          ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-400"
                          : source.status === "Warning"
                          ? "border-rose-500/30 bg-rose-500/10 text-rose-400"
                          : "border-amber-500/30 bg-amber-500/10 text-amber-400"
                      }`}
                    >
                      {source.status}
                    </span>
                  </td>
                  <td className="px-4 py-3.5 text-[#B5BBC5] text-xs">{source.cited}</td>
                  <td className="px-5 py-3.5 text-right">
                    <button className="text-xs font-semibold text-[#DCE6F2] hover:text-white cursor-pointer">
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
      <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs">
        <div className="flex items-start justify-between gap-4">
          <div>
            <div className="flex items-center gap-2 text-sm font-semibold text-[#F5F6F8]">
              <CircleHelp className="h-4 w-4 text-amber-400" />
              <span>Unanswered Query Gaps</span>
            </div>
            <p className="mt-1 text-xs text-[#8B93A1]">
              Customer queries where the model did not find reliable primary references.
            </p>
          </div>
          <button className="text-xs font-semibold text-[#DCE6F2] hover:text-white cursor-pointer">
            View all gaps
          </button>
        </div>

        <div className="mt-4 grid gap-3.5 md:grid-cols-3">
          {gapRows.map((gap) => (
            <div
              key={gap.topic}
              className="rounded-lg border border-[#1f212e] bg-[#0d0e12] p-4 flex flex-col justify-between hover:bg-[#181a24]/50 transition"
            >
              <div>
                <span className="inline-flex items-center rounded-md border border-amber-500/30 bg-amber-500/10 px-2 py-0.5 text-[11px] font-medium text-amber-400">
                  {gap.impact}
                </span>
                <div className="mt-2.5 text-xs sm:text-sm font-semibold text-[#F5F6F8]">{gap.topic}</div>
                <div className="mt-1 text-xs text-[#8B93A1]">{gap.queries} recorded sample queries</div>
              </div>

              <button className="mt-3 text-xs font-medium text-[#DCE6F2] hover:text-white text-left cursor-pointer">
                Draft article →
              </button>
            </div>
          ))}
        </div>
      </section>
    </div>
  );
}
