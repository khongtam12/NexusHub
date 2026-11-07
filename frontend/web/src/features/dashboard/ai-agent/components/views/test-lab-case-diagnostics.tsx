"use client";

import { BookOpen, ListChecks, RefreshCw, ShieldCheck, SlidersHorizontal } from "lucide-react";
import type { GoldenSuiteRun } from "@/services/fin-ai-test-lab.service";

type GoldenCaseEvaluation = GoldenSuiteRun["results"][number];
type ReviewArea = "knowledge" | "expectations" | "policies" | "instructions";

interface DiagnosticItem {
  area: ReviewArea;
  message: string;
}

function diagnoseEvaluation(evaluation: GoldenCaseEvaluation): DiagnosticItem[] {
  const diagnostics: DiagnosticItem[] = [];
  const failedSources = (evaluation.sourceDiagnostics ?? []).filter((item) => !item.passed);

  failedSources.forEach((source) => {
    const title = source.title || source.expected_source.title || "An expected source";
    switch (source.failure_code) {
      case "SOURCE_NOT_ACTIVE":
        diagnostics.push({
          area: "knowledge",
          message: `${title} is not included in the knowledge version used by this test.`,
        });
        break;
      case "SOURCE_NOT_RETRIEVED":
        diagnostics.push({
          area: "knowledge",
          message: `${title} was expected, but the search step did not find it.`,
        });
        break;
      case "SOURCE_NOT_CITED":
        diagnostics.push({
          area: "expectations",
          message: `${title} was found, but the test currently requires it to appear in the final answer.`,
        });
        break;
      case "VERSION_MISMATCH":
        diagnostics.push({
          area: "expectations",
          message: `${title} was used from a different version than this test expects.`,
        });
        break;
      default:
        diagnostics.push({
          area: "expectations",
          message: `${title} did not meet its saved source requirement.`,
        });
    }
  });

  if (!evaluation.sourcesMatch && failedSources.length === 0) {
    diagnostics.push({
      area: "knowledge",
      message: "The AI did not use all of the expected sources.",
    });
  }

  if (!evaluation.mediaMatches) {
    diagnostics.push({
      area: "knowledge",
      message: "The answer is missing an expected image or attachment.",
    });
  }

  if (!evaluation.policyMatches) {
    diagnostics.push({
      area: "policies",
      message: "The answer did not follow the expected business rule.",
    });
  }

  if (!evaluation.behaviorMatches) {
    diagnostics.push({
      area: evaluation.policyMatches ? "instructions" : "policies",
      message: evaluation.policyMatches
        ? "The AI did not take the expected action for this question."
        : "The policy decision led to a different action than expected.",
    });
  }

  // A failed result should normally set at least one signal above. Keep a safe,
  // user-facing fallback for older runs that do not contain complete signals.
  if (diagnostics.length === 0) {
    diagnostics.push({
      area: "instructions",
      message: "The answer differs from the expected result.",
    });
  }

  return diagnostics;
}

const areaConfig = {
  knowledge: {
    label: "Review knowledge",
    Icon: BookOpen,
    className: "border-sky-500/25 bg-sky-500/[0.08] text-sky-200 hover:bg-sky-500/15",
  },
  expectations: {
    label: "Review expected sources",
    Icon: ListChecks,
    className: "border-cyan-500/25 bg-cyan-500/[0.08] text-cyan-200 hover:bg-cyan-500/15",
  },
  policies: {
    label: "Review policies",
    Icon: ShieldCheck,
    className: "border-amber-500/25 bg-amber-500/[0.08] text-amber-200 hover:bg-amber-500/15",
  },
  instructions: {
    label: "Review instructions",
    Icon: SlidersHorizontal,
    className: "border-violet-500/25 bg-violet-500/[0.08] text-violet-200 hover:bg-violet-500/15",
  },
} satisfies Record<ReviewArea, {
  label: string;
  Icon: typeof BookOpen;
  className: string;
}>;

export function TestLabCaseDiagnostics({
  evaluation,
  onOpenKnowledge,
  onOpenPolicies,
  onOpenInstructions,
  onReviewExpectedSources,
  onRetry,
}: {
  evaluation: GoldenCaseEvaluation;
  onOpenKnowledge?: () => void;
  onOpenPolicies?: () => void;
  onOpenInstructions?: () => void;
  onReviewExpectedSources?: () => void;
  onRetry?: () => void;
}) {
  if (evaluation.status === "PASSED") return null;

  if (evaluation.status === "ERROR") {
    return (
      <div className="mt-2 rounded-lg border border-amber-500/20 bg-amber-500/5 p-2.5">
        <p className="text-[10px] font-medium text-amber-200">The test could not be completed.</p>
        <p className="mt-0.5 text-[9px] leading-4 text-[#8B93A1]">
          This is a temporary processing error, not evidence that the question or setup is wrong.
        </p>
        {onRetry && (
          <button
            type="button"
            onClick={onRetry}
            className="mt-2 inline-flex h-7 items-center gap-1.5 rounded-md border border-amber-500/25 bg-amber-500/10 px-2.5 text-[9px] font-semibold text-amber-200 hover:bg-amber-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-400"
          >
            <RefreshCw className="h-3 w-3" />
            Run tests again
          </button>
        )}
      </div>
    );
  }

  const diagnostics = diagnoseEvaluation(evaluation);
  const areas = Array.from(new Set(diagnostics.map((item) => item.area)));
  const handlers: Record<ReviewArea, (() => void) | undefined> = {
    knowledge: onOpenKnowledge,
    expectations: onReviewExpectedSources,
    policies: onOpenPolicies,
    instructions: onOpenInstructions,
  };

  return (
    <div className="mt-2 rounded-lg border border-rose-500/15 bg-rose-500/[0.035] p-2.5">
      <p className="text-[10px] font-medium text-rose-200">What needs attention</p>
      <ul className="mt-1 space-y-1 text-[9px] leading-4 text-[#A9B0BC]">
        {diagnostics.map((item, index) => (
          <li key={`${item.area}-${index}`} className="flex gap-1.5">
            <span aria-hidden="true" className="mt-[7px] h-1 w-1 shrink-0 rounded-full bg-rose-300/70" />
            <span>{item.message}</span>
          </li>
        ))}
      </ul>
      <div className="mt-2 flex flex-wrap gap-1.5">
        {areas.map((area) => {
          const { label, Icon, className } = areaConfig[area];
          const handler = handlers[area];
          if (!handler) return null;
          return (
            <button
              key={area}
              type="button"
              onClick={handler}
              className={`inline-flex h-7 items-center gap-1.5 rounded-md border px-2.5 text-[9px] font-semibold focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA] ${className}`}
            >
              <Icon className="h-3 w-3" />
              {label}
            </button>
          );
        })}
      </div>
    </div>
  );
}

