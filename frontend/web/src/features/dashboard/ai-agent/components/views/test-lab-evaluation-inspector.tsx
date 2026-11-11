"use client";

import Link from "next/link";
import { Tooltip } from "antd";
import { Check, ExternalLink, FileText, RefreshCw, X } from "lucide-react";
import { buildKnowledgeContentHref } from "@/lib/knowledge-navigation";
import type {
  PolicyAssertionAction,
  TestLabCitation,
  TestLabFeedback,
  TestLabResult,
  TestLabRunRecord,
} from "@/services/fin-ai-test-lab.service";

interface CitationGroup {
  key: string;
  title: string;
  logicalContentId: string | null;
  pages: number[];
  citations: TestLabCitation[];
}

const customerPolicyActionLabels: Record<PolicyAssertionAction, string> = {
  ALLOW: "AI can answer",
  BLOCK: "AI must not answer",
  FORCE_HANDOFF: "Transfer to a teammate",
  REDACT: "Protect sensitive information",
};

function groupCitations(citations: TestLabCitation[]): CitationGroup[] {
  const groups = new Map<string, CitationGroup>();

  for (const citation of citations) {
    const key = citation.logical_content_id || citation.document_id;
    const existing = groups.get(key);
    const group = existing ?? {
      key,
      title: citation.title?.trim() || "Knowledge document",
      logicalContentId: citation.logical_content_id ?? null,
      pages: [],
      citations: [],
    };

    if (group.title === "Knowledge document" && citation.title?.trim()) {
      group.title = citation.title.trim();
    }
    if (citation.page_number != null && !group.pages.includes(citation.page_number)) {
      group.pages.push(citation.page_number);
    }
    group.citations.push(citation);
    groups.set(key, group);
  }

  return Array.from(groups.values()).map((group) => ({
    ...group,
    pages: group.pages.sort((left, right) => left - right),
  }));
}

function KnowledgeDocumentLinks({
  contentId,
  returnTo,
  title,
}: {
  contentId: string;
  returnTo: string;
  title: string;
}) {
  const href = buildKnowledgeContentHref(contentId, {
    returnTo,
    returnContext: "test-lab",
  });

  return (
    <div className="mt-2 inline-flex items-center gap-1.5">
      <Tooltip title="Opens here. Use Ctrl/⌘ + click to open in a new tab.">
        <Link
          href={href}
          className="inline-flex items-center rounded-sm text-[10px] font-medium text-[#AAA8FF] hover:text-[#C5C3FF] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
        >
          View document
        </Link>
      </Tooltip>
      <Tooltip title="Open in new tab">
        <a
          href={href}
          target="_blank"
          rel="noopener noreferrer"
          aria-label={`Open ${title} in a new tab`}
          className="inline-flex size-6 items-center justify-center rounded-md border border-[#343D4C] text-[#8B93A1] transition-colors hover:border-[#8582EA]/60 hover:bg-[#8582EA]/10 hover:text-[#C5C3FF] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
        >
          <ExternalLink className="h-3 w-3" aria-hidden="true" />
        </a>
      </Tooltip>
    </div>
  );
}

export function TestLabEvaluationInspector({
  result,
  activeRun,
  feedbackSaving,
  goldenCreating,
  hasSavedTestCase,
  onSetFeedback,
  onCreateGoldenCase,
  onOpenPolicies,
}: {
  result: TestLabResult | null;
  activeRun: TestLabRunRecord | null;
  feedbackSaving: TestLabFeedback | null;
  goldenCreating: boolean;
  hasSavedTestCase: boolean;
  onSetFeedback: (feedback: TestLabFeedback) => void;
  onCreateGoldenCase: () => void;
  onOpenPolicies?: () => void;
}) {
  const citationGroups = groupCitations(result?.citations ?? []);
  const appliedPolicyDecisions = (result?.policy_decisions ?? []).filter(
    (decision) => Boolean(decision.matched_rule_code) || decision.action !== "ALLOW",
  );

  return (
    <aside className="no-scrollbar overflow-y-auto border-l border-[#242A35] bg-[#0B0D12] p-4">
      <h2 className="border-b border-[#242A35] pb-3 text-xs font-semibold text-[#F5F6F8]">
        Why the AI answered this way
      </h2>

      {result ? (
        <div className="space-y-4 pt-4">
          <section>
            <div className="text-xs font-medium text-[#8B93A1]">Knowledge check</div>
            <div className={`mt-2 rounded-lg border p-3 ${result.safe_chunk_count ? "border-emerald-500/20 bg-emerald-500/[0.06]" : "border-amber-500/20 bg-amber-500/[0.06]"}`}>
              <div className="flex items-start gap-2">
                {result.safe_chunk_count
                  ? <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-400" />
                  : <FileText className="mt-0.5 h-3.5 w-3.5 shrink-0 text-amber-400" />}
                <div>
                  <p className="text-xs font-medium text-[#F5F6F8]">
                    {result.safe_chunk_count
                      ? `${result.safe_chunk_count} relevant section${result.safe_chunk_count === 1 ? "" : "s"} supported this answer`
                      : "No approved knowledge supported this answer"}
                  </p>
                  <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">
                    Checked {result.retrieved_count} section{result.retrieved_count === 1 ? "" : "s"} across {citationGroups.length} source{citationGroups.length === 1 ? "" : "s"}.
                  </p>
                </div>
              </div>
            </div>
          </section>

          <section>
            <div className="mb-2 text-xs font-medium text-[#8B93A1]">Business rules</div>
            {appliedPolicyDecisions.length ? (
              <div className="space-y-2">
                {appliedPolicyDecisions.map((decision) => (
                  <div key={`${decision.stage}-${decision.matched_rule_code ?? decision.action}`} className="rounded-lg border border-amber-500/20 bg-amber-500/[0.06] p-3">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="truncate text-xs font-medium text-[#F5F6F8]">
                          {decision.matched_rule_name || decision.matched_rule_code || "Business policy"}
                        </p>
                        <p className="mt-1 text-[10px] text-[#AEB6C4]">{customerPolicyActionLabels[decision.action]}</p>
                        {decision.matched_phrase && (
                          <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">Matched phrase: &ldquo;{decision.matched_phrase}&rdquo;</p>
                        )}
                      </div>
                      {onOpenPolicies && (
                        <button type="button" onClick={onOpenPolicies} className="shrink-0 text-[10px] font-medium text-[#AAA8FF] hover:text-[#C5C3FF] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]">
                          View policies
                        </button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            ) : (
              <div className="flex items-start gap-2 rounded-lg border border-[#242A35] bg-[#141820] p-3">
                <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-400" />
                <div>
                  <p className="text-xs font-medium text-[#F5F6F8]">No policy changed this answer</p>
                  <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">The AI was allowed to continue normally.</p>
                </div>
              </div>
            )}
          </section>

          <section>
            <div className="mb-2 text-xs font-medium text-[#8B93A1]">Sources used</div>
            <div className="space-y-2">
              {citationGroups.length ? (
                citationGroups.map((group) => (
                  <div key={group.key} className="rounded-lg border border-[#242A35] bg-[#141820] p-3">
                    <div className="flex gap-2">
                      <FileText className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#DCE6F2]" />
                      <div className="min-w-0">
                        <p className="truncate text-xs font-semibold text-[#F5F6F8]">{group.title}</p>
                        <p className="mt-1 text-[10px] leading-4 text-[#8B93A1]">
                          {group.pages.length ? `Page${group.pages.length === 1 ? "" : "s"} ${group.pages.join(", ")}` : "Document source"}
                          {` · ${group.citations.length} supporting section${group.citations.length === 1 ? "" : "s"}`}
                        </p>
                        {group.logicalContentId && activeRun && (
                          <KnowledgeDocumentLinks
                            contentId={group.logicalContentId}
                            returnTo={`/dashboard/ai-agent?tab=test&runId=${encodeURIComponent(activeRun.id)}`}
                            title={group.title}
                          />
                        )}
                      </div>
                    </div>
                    <details className="mt-2 border-t border-[#242A35] pt-2 text-[10px] text-[#8B93A1]">
                      <summary className="cursor-pointer select-none font-medium text-[#AEB6C4]">Show supporting excerpts</summary>
                      <div className="mt-2 space-y-2">
                        {group.citations.map((citation) => (
                          <div key={citation.chunk_id} className="rounded-md bg-[#0B0D12] p-2">
                            {(citation.section_title || citation.page_number != null) && (
                              <p className="mb-1 text-[9px] font-medium text-[#697386]">
                                {[citation.section_title, citation.page_number != null ? `Page ${citation.page_number}` : null].filter(Boolean).join(" · ")}
                              </p>
                            )}
                            <p className="line-clamp-4 leading-4">{citation.content_preview}</p>
                          </div>
                        ))}
                      </div>
                    </details>
                  </div>
                ))
              ) : (
                <p className="rounded-lg border border-[#242A35] bg-[#141820] p-3 text-xs text-[#8B93A1]">No source document was cited.</p>
              )}
            </div>
          </section>

          <section className="border-t border-[#242A35] pt-3">
            <div className="mb-2 text-xs font-medium text-[#8B93A1]">Was this answer correct?</div>
            <div className="grid grid-cols-3 gap-1.5">
              <button
                onClick={() => onSetFeedback("CORRECT")}
                disabled={Boolean(feedbackSaving)}
                aria-pressed={activeRun?.feedback === "CORRECT"}
                className={`rounded-lg border py-1.5 text-xs font-medium text-emerald-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "CORRECT" ? "border-emerald-400 bg-emerald-500/25 ring-1 ring-emerald-400/40" : "border-emerald-500/30 bg-emerald-500/10 hover:bg-emerald-500/20"}`}
              >
                {feedbackSaving === "CORRECT" ? <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" /> : <Check className="mr-1 inline h-3 w-3" />}
                Yes
              </button>
              <button
                onClick={() => onSetFeedback("NEEDS_REVIEW")}
                disabled={Boolean(feedbackSaving)}
                aria-pressed={activeRun?.feedback === "NEEDS_REVIEW"}
                className={`rounded-lg border py-1.5 text-xs font-medium text-amber-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "NEEDS_REVIEW" ? "border-amber-400 bg-amber-500/25 ring-1 ring-amber-400/40" : "border-amber-500/30 bg-amber-500/10 hover:bg-amber-500/20"}`}
              >
                {feedbackSaving === "NEEDS_REVIEW" && <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" />}
                Needs review
              </button>
              <button
                onClick={() => onSetFeedback("INCORRECT")}
                disabled={Boolean(feedbackSaving)}
                aria-pressed={activeRun?.feedback === "INCORRECT"}
                className={`rounded-lg border py-1.5 text-xs font-medium text-rose-400 transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 disabled:cursor-wait disabled:opacity-60 ${activeRun?.feedback === "INCORRECT" ? "border-rose-400 bg-rose-500/25 ring-1 ring-rose-400/40" : "border-rose-500/30 bg-rose-500/10 hover:bg-rose-500/20"}`}
              >
                {feedbackSaving === "INCORRECT" ? <RefreshCw className="mr-1 inline h-3 w-3 animate-spin" /> : <X className="mr-1 inline h-3 w-3" />}
                No
              </button>
            </div>
            {activeRun?.feedback && (
              <p className="mt-2 flex items-center gap-1.5 text-[10px] text-[#8B93A1]" role="status">
                <Check className="h-3 w-3 text-emerald-400" />
                Review saved. You can change it at any time.
              </p>
            )}
            <button
              onClick={onCreateGoldenCase}
              disabled={activeRun?.feedback !== "CORRECT" || goldenCreating || hasSavedTestCase}
              className="mt-3 flex h-9 w-full items-center justify-center gap-2 rounded-lg border border-[#242A35] bg-[#141820] text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              {goldenCreating && <RefreshCw className="h-3 w-3 animate-spin" />}
              {goldenCreating ? "Saving test case…" : hasSavedTestCase ? "Saved as a test case" : "Save as test case"}
            </button>
            {activeRun?.feedback !== "CORRECT" && (
              <p className="mt-1.5 text-[10px] leading-4 text-[#697386]">Select &ldquo;Yes&rdquo; to save this response as an expected test answer.</p>
            )}
          </section>
        </div>
      ) : (
        <p className="pt-4 text-xs leading-relaxed text-[#8B93A1]">
          Ask a question to see which business rules and knowledge sources shaped the answer.
        </p>
      )}
    </aside>
  );
}

