import { create } from "zustand";
import { conversationService, type AgentStatus } from "@/services/conversation.service";

type AgentAvailabilityState = {
  status: AgentStatus["status"] | null;
  awayBecauseIdle: boolean;
  updating: boolean;
  failed: boolean;
  refresh: () => Promise<void>;
  setAway: (away: boolean, options?: { idle?: boolean }) => Promise<void>;
};

export const useAgentAvailabilityStore = create<AgentAvailabilityState>()((set) => ({
  status: null,
  awayBecauseIdle: false,
  updating: false,
  failed: false,

  refresh: async () => {
    try {
      const result = await conversationService.getOwnAgentStatus();
      set((state) => ({
        status: result.status,
        awayBecauseIdle: result.status === "AWAY" && state.awayBecauseIdle,
        failed: false,
      }));
    } catch {
      set({ failed: true });
    }
  },

  setAway: async (away, options) => {
    set({ updating: true });
    try {
      const result = await conversationService.updateAgentStatus(away ? "AWAY" : "ONLINE");
      set({
        status: result.status,
        awayBecauseIdle: away && !!options?.idle,
        updating: false,
        failed: false,
      });
    } catch {
      set({ updating: false, failed: true });
    }
  },
}));
