import { create } from "zustand";
import { brandService } from "@/services/brand.service";
import { channelService } from "@/services/channel.service";
import { membershipService } from "@/services/membership.service";
import { knowledgeStatsService } from "@/services/knowledge-stats.service";
import { finAiDeploymentService } from "@/services/fin-ai-deployment.service";

export type SetupStepId = "channel" | "teammates" | "brand" | "knowledge" | "fin";

export type SetupStatus = Record<SetupStepId, boolean>;

type SetupChecklistState = {
  tenantId: string | null;
  status: SetupStatus | null;
  loading: boolean;
  load: (tenantId: string, force?: boolean) => Promise<void>;
};

const inFlight = new Map<string, Promise<SetupStatus>>();

async function check(task: () => Promise<boolean>): Promise<boolean> {
  try {
    return await task();
  } catch {
    return false;
  }
}

function fetchStatus(tenantId: string): Promise<SetupStatus> {
  const existing = inFlight.get(tenantId);
  if (existing) return existing;

  const request = (async () => {
    const [channel, teammates, brand, knowledge, fin] = await Promise.all([
      check(async () => (await channelService.getChannelsByTenant(tenantId)).some((c) => c.isActive)),
      check(async () => {
        const members = await membershipService.getTeammates(tenantId, { limit: 2 });
        if (members.length > 1) return true;
        const pending = await membershipService.getPendingInvitations(tenantId);
        return pending.length > 0;
      }),
      check(async () => {
        const brands = await brandService.listBrands();
        const primary = brands.find((b) => b.isDefault) ?? brands[0];
        return !!primary?.logoUrl;
      }),
      check(async () => (await knowledgeStatsService.contentCounts()).some((c) => c.totalActive > 0)),
      check(async () => (await finAiDeploymentService.get()).global_enabled === true),
    ]);
    return { channel, teammates, brand, knowledge, fin };
  })();

  inFlight.set(tenantId, request);
  request.finally(() => inFlight.delete(tenantId));
  return request;
}

export const useSetupChecklistStore = create<SetupChecklistState>()((set, get) => ({
  tenantId: null,
  status: null,
  loading: false,
  load: async (tenantId, force = false) => {
    if (!tenantId) return;
    const state = get();
    if (!force && state.tenantId === tenantId && (state.status || state.loading)) return;
    set((prev) => ({
      tenantId,
      loading: true,
      status: prev.tenantId === tenantId ? prev.status : null,
    }));
    const status = await fetchStatus(tenantId);
    if (get().tenantId === tenantId) {
      set({ status, loading: false });
    }
  },
}));
