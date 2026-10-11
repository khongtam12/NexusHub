"use client";

import { useState } from "react";
import {
  Bot,
  Save,
  RotateCcw,
  Shield,
  Clock,
  Check,
  Sparkles,
} from "lucide-react";

interface InstructionsViewProps {
  prompt: string;
  onChangePrompt: (val: string) => void;
}

export function InstructionsView({ prompt, onChangePrompt }: InstructionsViewProps) {
  const [tone, setTone] = useState<string>("friendly");
  const [language, setLanguage] = useState<string>("en");
  const [maxTokens, setMaxTokens] = useState<number>(350);
  const [isSaved, setIsSaved] = useState(false);

  const handleSave = () => {
    setIsSaved(true);
    setTimeout(() => setIsSaved(false), 2000);
  };

  return (
    <div className="space-y-6 p-5 sm:p-7 max-w-7xl font-sans text-slate-300">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/8 pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-300">
            Prompt Engineering & Persona
          </div>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight text-white">
            System Instructions
          </h1>
          <p className="mt-1.5 text-sm text-slate-400">
            Define conversational tone, grounding constraints, and communication language policies.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            onClick={() =>
              onChangePrompt(
                "Respond helpfully, clearly, and concisely in English. Only reference verified knowledge sources. If information is incomplete, request clarification or offer seamless handoff to human support."
              )
            }
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/5 px-3 py-2 text-xs font-medium text-slate-300 hover:bg-white/10 hover:text-white transition cursor-pointer"
          >
            <RotateCcw className="h-3.5 w-3.5 text-slate-400" />
            <span>Reset Default</span>
          </button>

          <button
            onClick={handleSave}
            className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-500 px-3.5 py-2 text-xs font-semibold text-white transition hover:bg-indigo-400 cursor-pointer shadow-sm active:scale-95"
          >
            {isSaved ? <Check className="h-3.5 w-3.5" /> : <Save className="h-3.5 w-3.5" />}
            <span>{isSaved ? "Saved Draft" : "Save Draft v3"}</span>
          </button>
        </div>
      </div>

      <div className="grid gap-5 xl:grid-cols-[1.3fr_0.7fr]">
        {/* Left: Prompt & Tuning Settings */}
        <div className="space-y-5">
          {/* Main Prompt Card */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2.5">
                <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-white/5 border border-white/8 text-indigo-300">
                  <Bot className="h-4 w-4" />
                </div>
                <div>
                  <h2 className="text-sm font-semibold text-white">Core Agent Prompt</h2>
                  <p className="text-xs text-slate-500">Base directives guiding agent reasoning</p>
                </div>
              </div>
              <span className="rounded-full border border-white/10 bg-white/5 px-2.5 py-0.5 text-[11px] font-mono text-slate-400">
                Draft v3
              </span>
            </div>

            <div className="mt-4">
              <textarea
                value={prompt}
                onChange={(e) => onChangePrompt(e.target.value)}
                rows={6}
                aria-label="Core Agent Prompt"
                className="w-full resize-y rounded-xl border border-white/10 bg-[#0c0d11] p-3.5 font-mono text-xs leading-relaxed text-slate-200 outline-none transition placeholder-slate-600 focus:border-indigo-500/50 focus:ring-1 focus:ring-indigo-500/30"
                placeholder="Enter behavioral guidelines and response constraints..."
              />
            </div>

            <div className="mt-3 flex flex-wrap items-center gap-2">
              <span className="text-[11px] font-medium text-slate-500">Suggested tokens:</span>
              {["Helpful & Grounded", "Concise Sentences", "Verify Order ID", "Strict Policy Bounds"].map((tag) => (
                <button
                  key={tag}
                  type="button"
                  onClick={() => onChangePrompt(prompt ? `${prompt} ${tag}.` : tag)}
                  className="rounded-lg border border-white/8 bg-white/5 px-2.5 py-1 text-[11px] text-slate-400 transition hover:bg-white/10 hover:text-white cursor-pointer"
                >
                  +{tag}
                </button>
              ))}
            </div>
          </section>

          {/* Tone & Parameters */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm space-y-4">
            <div>
              <h2 className="text-sm font-semibold text-white">Communication Style & Persona</h2>
              <p className="text-xs text-slate-500">Select standard conversational tone parameters</p>
            </div>

            <div className="grid gap-3 sm:grid-cols-3">
              {[
                { id: "friendly", label: "Friendly & Warm", desc: "Approachable tone, welcoming greetings." },
                { id: "formal", label: "Professional B2B", desc: "Structured, concise enterprise style." },
                { id: "concise", label: "Direct & Brief", desc: "Straight to answers with zero fluff." },
              ].map((item) => (
                <button
                  key={item.id}
                  onClick={() => setTone(item.id)}
                  className={`rounded-xl border p-3.5 text-left transition cursor-pointer ${
                    tone === item.id
                      ? "border-indigo-500/40 bg-indigo-600/10 text-white shadow-xs"
                      : "border-white/8 bg-white/[0.02] hover:border-white/15 hover:bg-white/5 text-slate-400"
                  }`}
                >
                  <div className={`text-xs font-semibold ${tone === item.id ? "text-indigo-300" : "text-slate-200"}`}>
                    {item.label}
                  </div>
                  <div className="mt-1 text-[11px] leading-relaxed text-slate-500">{item.desc}</div>
                </button>
              ))}
            </div>

            {/* Language & Length */}
            <div className="pt-3 border-t border-white/8 grid gap-4 sm:grid-cols-2">
              <div>
                <label className="text-xs font-medium text-slate-300">Primary Language</label>
                <select
                  value={language}
                  onChange={(e) => setLanguage(e.target.value)}
                  className="mt-1.5 w-full rounded-xl border border-white/10 bg-[#0c0d11] px-3 py-2 text-xs text-slate-200 outline-none cursor-pointer focus:border-indigo-500/50"
                >
                  <option value="en">English (Primary)</option>
                  <option value="vi">Vietnamese (Tiếng Việt)</option>
                  <option value="auto">Auto-detect customer language</option>
                  <option value="bilingual">Multilingual fallback</option>
                </select>
              </div>

              <div>
                <div className="flex justify-between text-xs font-medium text-slate-300">
                  <span>Max Response Length</span>
                  <span className="font-mono text-indigo-300">{maxTokens} words</span>
                </div>
                <input
                  type="range"
                  min="150"
                  max="600"
                  step="50"
                  value={maxTokens}
                  onChange={(e) => setMaxTokens(Number(e.target.value))}
                  aria-label="Max Response Length"
                  className="mt-3 w-full accent-indigo-500 cursor-pointer"
                />
              </div>
            </div>
          </section>
        </div>

        {/* Right: Live Preview & Version History */}
        <div className="space-y-5">
          {/* Live Preview Card */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm">
            <div className="flex items-center gap-2">
              <Sparkles className="h-4 w-4 text-indigo-300" />
              <h2 className="text-sm font-semibold text-white">Response Sample</h2>
            </div>
            <p className="mt-1 text-xs text-slate-500">Live preview of assistant persona styling</p>

            <div className="mt-4 rounded-xl border border-white/8 bg-[#0c0d11] p-4">
              <div className="flex items-center gap-2.5">
                <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-indigo-600/20 text-xs font-bold text-indigo-300 border border-indigo-500/30">
                  N
                </div>
                <div>
                  <div className="text-xs font-medium text-white">Nexus Assistant</div>
                  <div className="text-[10px] text-slate-500">Grounded in Knowledge</div>
                </div>
              </div>

              <div className="mt-3 rounded-xl bg-white/5 p-3 text-xs text-slate-300 leading-relaxed border border-white/5">
                Hello! You can return or exchange items within 7 days of delivery, provided the product remains unused with original tags. Could you share your order number so I can check your order eligibility?
              </div>

              <div className="mt-2.5 flex items-center gap-1.5 text-[11px] text-slate-500">
                <Shield className="h-3.5 w-3.5 text-indigo-400" />
                <span>Citation: Return & Exchange Policy 2026</span>
              </div>
            </div>
          </section>

          {/* Version History Card */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm">
            <div className="flex items-center justify-between pb-3 border-b border-white/8">
              <div className="flex items-center gap-2">
                <Clock className="h-4 w-4 text-slate-400" />
                <h2 className="text-sm font-semibold text-white">Revision History</h2>
              </div>
              <span className="text-[10px] text-slate-500 font-mono">2 revisions</span>
            </div>

            <div className="mt-4 space-y-3 border-l border-white/8 pl-3.5 text-xs">
              <div className="relative">
                <div className="absolute -left-[19px] top-1 h-2 w-2 rounded-full bg-indigo-400" />
                <div className="flex items-center gap-2">
                  <span className="font-semibold text-white">Draft v3</span>
                  <span className="rounded-full bg-indigo-500/20 border border-indigo-500/30 px-2 py-0.2 text-[9px] font-medium text-indigo-300">Current</span>
                </div>
                <div className="mt-0.5 text-[11px] text-slate-400">Added order identifier verification rule (Today)</div>
              </div>

              <div className="relative">
                <div className="absolute -left-[19px] top-1 h-2 w-2 rounded-full bg-slate-600" />
                <div className="flex items-center gap-2">
                  <span className="font-semibold text-slate-400">Live v2</span>
                  <span className="rounded-full bg-white/5 border border-white/8 px-2 py-0.2 text-[9px] font-medium text-slate-400">Production</span>
                </div>
                <div className="mt-0.5 text-[11px] text-slate-500">Published on Oct 3, 2026 by Workspace Admin</div>
              </div>
            </div>
          </section>
        </div>
      </div>
    </div>
  );
}
