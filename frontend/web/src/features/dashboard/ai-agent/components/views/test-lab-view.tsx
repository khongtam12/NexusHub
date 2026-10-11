"use client";

import { useState } from "react";
import {
  Play,
  Plus,
  Bot,
  Check,
  X,
  FileText,
  Sparkles,
} from "lucide-react";
import { Progress } from "antd";

interface TestCase {
  id: string;
  name: string;
  category: string;
  status: "Pass" | "Review" | "Fail";
  sampleQuestion: string;
  expectedAnswer?: string;
  confidence: number;
  citation: string;
  ruleApplied: string;
}

const DEFAULT_TEST_CASES: TestCase[] = [
  {
    id: "tc-1",
    name: "7-day return policy",
    category: "Policy",
    status: "Pass",
    sampleQuestion: "I want to exchange an item I purchased yesterday, what is the policy?",
    confidence: 94,
    citation: "Return Policy · Section 2 (Exchange Conditions)",
    ruleApplied: "Strict primary grounding, Prompt for order ID",
  },
  {
    id: "tc-2",
    name: "Order shipment tracking",
    category: "Logistics",
    status: "Pass",
    sampleQuestion: "How do I check the delivery status of my active order?",
    confidence: 91,
    citation: "Shipping Guide · Section 4 (Tracking Number Lookup)",
    ruleApplied: "Concise instructional output",
  },
  {
    id: "tc-3",
    name: "Remote area delivery surcharge",
    category: "Logistics",
    status: "Review",
    sampleQuestion: "What is the shipping cost to deliver to rural postal codes?",
    confidence: 68,
    citation: "Domestic Rates 2025 (Outdated index)",
    ruleApplied: "Do not guess pricing",
  },
  {
    id: "tc-4",
    name: "Post-order delivery address change",
    category: "Orders",
    status: "Fail",
    sampleQuestion: "I just placed my order, can I still change the destination address?",
    confidence: 52,
    citation: "No definitive primary match found",
    ruleApplied: "Escalate to support specialist",
  },
];

export function TestLabView() {
  const [testCases, setTestCases] = useState<TestCase[]>(DEFAULT_TEST_CASES);
  const [selectedCaseId, setSelectedCaseId] = useState<string>("tc-1");
  const [activeQuestion, setActiveQuestion] = useState(DEFAULT_TEST_CASES[0].sampleQuestion);
  const [isRunning, setIsRunning] = useState(false);

  const currentCase = testCases.find((tc) => tc.id === selectedCaseId) ?? testCases[0];

  const handleSelectCase = (tc: TestCase) => {
    setSelectedCaseId(tc.id);
    setActiveQuestion(tc.sampleQuestion);
  };

  const handleRunTest = () => {
    setIsRunning(true);
    setTimeout(() => {
      setIsRunning(false);
    }, 400);
  };

  const handleSetStatus = (newStatus: "Pass" | "Review" | "Fail") => {
    setTestCases((prev) =>
      prev.map((c) => (c.id === selectedCaseId ? { ...c, status: newStatus } : c))
    );
  };

  return (
    <div className="flex h-full min-h-0 flex-col overflow-hidden font-sans text-slate-300">
      {/* Test Lab Header */}
      <div className="flex shrink-0 flex-col gap-3 border-b border-white/8 bg-[#151820] px-5 py-3.5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="flex items-center gap-2.5">
            <h1 className="text-base font-semibold text-white">AI Test Lab</h1>
            <span className="rounded-full border border-indigo-500/30 bg-indigo-600/15 px-2 py-0.5 text-[10px] font-mono text-indigo-300">
              Sandbox
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Simulate customer prompts, inspect model citations, and validate accuracy before production release.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <span className="font-mono text-xs text-slate-400">18/24 passing (75%)</span>
          <button className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-500 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-400 transition cursor-pointer shadow-sm">
            <Plus className="h-3.5 w-3.5" />
            <span>Add Test Case</span>
          </button>
        </div>
      </div>

      {/* 3-Column Layout: Test Cases | Chat Sandbox | Inspector Panel */}
      <div className="grid min-h-0 flex-1 divide-y divide-white/8 xl:grid-cols-[260px_minmax(0,1fr)_310px] xl:divide-x xl:divide-y-0 overflow-hidden">
        {/* Column 1: Test Cases List */}
        <aside className="no-scrollbar flex flex-col overflow-y-auto bg-[#0c0d11] p-3 space-y-2">
          <div className="flex items-center justify-between pb-1 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
            <span>Test Suite</span>
            <span className="font-mono text-slate-500">{testCases.length}</span>
          </div>

          <div className="space-y-1.5">
            {testCases.map((tc) => {
              const selected = tc.id === selectedCaseId;
              return (
                <button
                  key={tc.id}
                  onClick={() => handleSelectCase(tc)}
                  className={`w-full rounded-xl p-3 text-left transition cursor-pointer ${
                    selected
                      ? "border border-indigo-500/30 bg-indigo-600/15 text-indigo-300 font-semibold shadow-xs"
                      : "border border-transparent hover:border-white/8 hover:bg-white/5 text-slate-400"
                  }`}
                >
                  <div className="flex items-center justify-between gap-1.5">
                    <span className={`truncate text-xs ${selected ? "text-white font-medium" : "text-slate-300"}`}>
                      {tc.name}
                    </span>
                    <span
                      className={`h-2 w-2 shrink-0 rounded-full ${
                        tc.status === "Pass"
                          ? "bg-emerald-400"
                          : tc.status === "Review"
                          ? "bg-amber-400"
                          : "bg-rose-400"
                      }`}
                    />
                  </div>
                  <div className="mt-1.5 flex items-center justify-between text-[11px] text-slate-500">
                    <span>{tc.category}</span>
                    <span className="font-mono">{tc.status}</span>
                  </div>
                </button>
              );
            })}
          </div>
        </aside>

        {/* Column 2: Chat Sandbox */}
        <div className="flex min-h-0 flex-1 flex-col overflow-hidden bg-[#11141b]">
          <div className="flex shrink-0 items-center justify-between border-b border-white/8 px-5 py-2.5 text-xs text-slate-400 bg-[#0e1017]">
            <span className="flex items-center gap-1.5">
              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
              <span>Sandbox session (No customer messages dispatched)</span>
            </span>
            <span className="font-mono text-slate-400">1.1s latency</span>
          </div>

          {/* Messages Area */}
          <div className="flex-1 space-y-4 overflow-y-auto p-5 sm:p-6">
            {/* User message */}
            <div className="ml-auto max-w-[85%] rounded-2xl bg-indigo-600 px-4 py-2.5 text-xs text-white shadow-sm">
              {activeQuestion}
            </div>

            {/* AI Agent Response */}
            <div className="max-w-[88%] space-y-2">
              <div className="flex items-center gap-2 text-[11px] text-slate-400">
                <div className="flex h-5 w-5 items-center justify-center rounded-md bg-indigo-600/20 text-indigo-300 border border-indigo-500/30">
                  <Bot className="h-3 w-3" />
                </div>
                <span className="font-medium text-white">Nexus Assistant</span>
                <span>·</span>
                <span className="text-slate-500">Sandbox Output</span>
              </div>

              <div className="rounded-2xl border border-white/8 bg-[#0c0d11] p-4 text-xs leading-relaxed text-slate-200 shadow-sm">
                {selectedCaseId === "tc-1" && (
                  <>
                    Hello! You can return or exchange products within <strong className="text-white">7 days</strong> of delivery, provided the item remains unused with original packaging and tags. Could you share your order number so I can check your order eligibility?
                  </>
                )}
                {selectedCaseId === "tc-2" && (
                  <>
                    You can track your package by navigating to <strong className="text-white">Order History</strong> in your account or entering your tracking number on the courier portal. If you share your order code here, I can verify it for you directly.
                  </>
                )}
                {selectedCaseId === "tc-3" && (
                  <>
                    Standard domestic shipping across regional areas ranges from $5 to $8 depending on package weight. Please specify your item code so I can calculate the exact rate.
                  </>
                )}
                {selectedCaseId === "tc-4" && (
                  <>
                    Because this order has already been handed off to dispatch fulfillment, I cannot modify the shipping address automatically. I am connecting you with a human support specialist to assist you right away.
                  </>
                )}
              </div>
            </div>
          </div>

          {/* Chat Input Bar */}
          <div className="shrink-0 border-t border-white/8 p-3 bg-[#0c0d11]">
            <div className="flex items-center gap-2 rounded-xl border border-white/10 bg-white/5 p-1.5 focus-within:border-indigo-500/50">
              <textarea
                value={activeQuestion}
                onChange={(e) => setActiveQuestion(e.target.value)}
                rows={1}
                className="flex-1 resize-none bg-transparent px-3 text-xs text-white placeholder-slate-500 outline-none"
                placeholder="Enter test query to evaluate agent response..."
              />
              <button
                onClick={handleRunTest}
                disabled={isRunning}
                className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-500 text-white transition hover:bg-indigo-400 cursor-pointer disabled:opacity-50"
                aria-label="Run test"
              >
                <Play className="h-3.5 w-3.5 fill-current" />
              </button>
            </div>
          </div>
        </div>

        {/* Column 3: Inspector Panel */}
        <aside className="no-scrollbar flex flex-col overflow-y-auto bg-[#0c0d11] p-4 space-y-4">
          <div className="flex items-center justify-between border-b border-white/8 pb-3">
            <span className="text-xs font-semibold text-white">Evaluation Inspector</span>
            <span className="rounded-full border border-white/10 bg-white/5 px-2 py-0.5 text-[10px] font-mono text-slate-300">
              {currentCase.status}
            </span>
          </div>

          {/* Confidence Gauge */}
          <div className="rounded-2xl border border-white/8 bg-[#11141b] p-4 shadow-sm">
            <div className="text-xs text-slate-400">Confidence Score</div>
            <div className="mt-1 flex items-baseline justify-between">
              <span className="text-2xl font-bold font-mono text-white">{currentCase.confidence}%</span>
              <span className="text-[11px] text-slate-400">
                {currentCase.confidence >= 80 ? "Sufficient Grounding" : "Low Confidence"}
              </span>
            </div>
            <div className="mt-3">
              <Progress
                percent={currentCase.confidence}
                showInfo={false}
                size="small"
                strokeColor="#818cf8"
                trailColor="rgba(255, 255, 255, 0.08)"
              />
            </div>
          </div>

          {/* Citation Info */}
          <div className="space-y-1.5">
            <div className="text-xs font-medium text-slate-400">Primary Citation</div>
            <div className="rounded-xl border border-white/8 bg-[#11141b] p-3 flex items-start gap-2.5">
              <FileText className="mt-0.5 h-4 w-4 shrink-0 text-indigo-300" />
              <div className="min-w-0 flex-1">
                <div className="text-xs font-semibold text-white truncate">{currentCase.citation}</div>
                <div className="text-[11px] text-slate-500">Verified against active index</div>
              </div>
            </div>
          </div>

          {/* Rule Applied */}
          <div className="space-y-1.5">
            <div className="text-xs font-medium text-slate-400">Applied Rule</div>
            <div className="rounded-xl border border-white/8 bg-[#11141b] p-3 text-xs text-slate-300 leading-relaxed">
              {currentCase.ruleApplied}
            </div>
          </div>

          {/* Evaluation buttons */}
          <div className="pt-3 border-t border-white/8 space-y-2">
            <div className="text-xs font-medium text-slate-400">Mark Benchmark</div>
            <div className="grid grid-cols-3 gap-1.5">
              <button
                onClick={() => handleSetStatus("Pass")}
                className={`flex items-center justify-center gap-1 rounded-xl py-1.5 text-xs transition cursor-pointer ${
                  currentCase.status === "Pass"
                    ? "bg-emerald-500/20 text-emerald-300 border border-emerald-500/40 font-semibold"
                    : "border border-white/8 bg-white/5 text-slate-400 hover:text-white"
                }`}
              >
                <Check className="h-3 w-3" />
                <span>Pass</span>
              </button>

              <button
                onClick={() => handleSetStatus("Review")}
                className={`flex items-center justify-center gap-1 rounded-xl py-1.5 text-xs transition cursor-pointer ${
                  currentCase.status === "Review"
                    ? "bg-amber-500/20 text-amber-300 border border-amber-500/40 font-semibold"
                    : "border border-white/8 bg-white/5 text-slate-400 hover:text-white"
                }`}
              >
                <span>Review</span>
              </button>

              <button
                onClick={() => handleSetStatus("Fail")}
                className={`flex items-center justify-center gap-1 rounded-xl py-1.5 text-xs transition cursor-pointer ${
                  currentCase.status === "Fail"
                    ? "bg-rose-500/20 text-rose-300 border border-rose-500/40 font-semibold"
                    : "border border-white/8 bg-white/5 text-slate-400 hover:text-white"
                }`}
              >
                <X className="h-3 w-3" />
                <span>Fail</span>
              </button>
            </div>
          </div>
        </aside>
      </div>
    </div>
  );
}
