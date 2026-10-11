import { MentionableAgent } from "../../types/mention.types";
import { Avatar } from "@/components/ui/avatar";

interface MentionAutocompleteProps {
  visible: boolean;
  agents: MentionableAgent[];
  activeIndex: number;
  onSelect: (agent: MentionableAgent) => void;
}

export function MentionAutocomplete({
  visible,
  agents,
  activeIndex,
  onSelect,
}: MentionAutocompleteProps) {
  if (!visible || agents.length === 0) return null;

  return (
    <div className="absolute bottom-full left-0 mb-2 w-[22rem] max-h-72 overflow-hidden rounded-2xl border border-white/10 bg-[#1a1f2c] shadow-2xl z-30">
      <div className="px-3 py-2 text-[11px] font-semibold uppercase tracking-[0.18em] text-slate-400 border-b border-white/5">
        Mention teammate
      </div>
      <div className="max-h-64 overflow-y-auto no-scrollbar">
        {agents.map((agent, index) => {
          const isActive = index === activeIndex;

          return (
            <button
              key={agent.id}
              type="button"
              onClick={() => onSelect(agent)}
              className={[
                "flex w-full items-center gap-3 px-3 py-2.5 text-left transition",
                isActive ? "bg-white/10" : "hover:bg-white/5",
              ].join(" ")}
            >
              <Avatar
                src={agent.avatarUrl}
                name={agent.name}
                seed={agent.id}
                size={36}
                className="border border-white/10"
              />

              <div className="min-w-0 flex-1">
                <div className="truncate text-sm font-medium text-white">{agent.name}</div>
                <div className="truncate text-[11px] text-slate-400">
                  {agent.email || agent.role || "Teammate"}
                </div>
              </div>

              <div className="text-[10px] uppercase tracking-[0.18em] text-slate-500">
                @{agent.name}
              </div>
            </button>
          );
        })}
      </div>
    </div>
  );
}

