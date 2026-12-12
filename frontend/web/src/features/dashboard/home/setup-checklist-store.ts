import { create } from "zustand";
import { brandService } from "@/services/brand.service";
import { channelService } from "@/services/channel.service";
import { membershipService } from "@/services/membership.service";
import { knowledgeStatsService } from "@/services/knowledge-stats.service";
import {
  finAiDeploymentService,
  type FinAiDeploymentSettings,
} from "@/services/fin-ai-deployment.service";
import { useAuthStore } from "@/stores/auth-store";

export type SetupStepId = "channel" | "teammates" | "brand" | "knowledge" | "fin";

export type SetupStatus = Record<SetupStepId, boolean>;

type SetupChecklistState = {
  tenantId: string | null;
  status: SetupStatus | null;
  loading: boolean;
  loadedAt: number | null;
  finUpdate: { completed: boolean } | null;
  load: (tenantId: string) => Promise<void>;
  syncFinDeployment: (deployment: FinAiDeploymentSettings) => void;
};

const CHECKLIST_MAX_AGE_MS = 60_000;
const inFlight = new Map<string, Promise<SetupStatus>>();

function hasLiveFinDeployment(deployment: FinAiDeploymentSettings): boolean {
  if (!deployment.global_enabled || deployment.mode === "OFF") return false;
  return deployment.mode === "LIVE"
    || Object.values(deployment.channel_type_modes).includes("LIVE")
    || Object.values(deployment.channel_modes).includes("LIVE");
}

function resolveUserAccess() {
  const user = useAuthStore.getState().user;
  const role = (user?.tenantRole || (user && "role" in user && typeof user.role === "string" ? user.role : "") || "").toUpperCase();
  const isSuperAdmin = role === "OWNER" || role === "SYS_OWNER" || role === "SYS_ADMIN";
  const keys = new Set<string>();
  const activeModules = new Set<string>();

  for (const item of user?.permissions || []) {
    if (!item) continue;
    if (typeof item === "string" && item.trim().startsWith("{")) {
      try {
        const parsed = JSON.parse(item) as Record<string, { access?: string; granted?: unknown }>;
        for (const [mod, detail] of Object.entries(parsed)) {
          const access = (detail?.access || "").toUpperCase();
          if (access && access !== "NONE" && access !== "OFF") {
            activeModules.add(mod);
          }
          if (access === "ALL" || access === "FULL") {
            keys.add(`${mod}:*`);
          } else if (Array.isArray(detail?.granted)) {
            for (const g of detail.granted) {
              if (typeof g === "string") keys.add(g);
            }
          }
        }
      } catch {
        keys.add(item);
      }
    } else {
      keys.add(item);
    }
  }

  const can = (perm: string) => {
    if (isSuperAdmin) return true;
    const [mod] = perm.split(":");
    return keys.has(perm) || keys.has(`${mod}:*`);
  };
  const hasModule = (mod: string) => isSuperAdmin || activeModules.has(mod) || keys.has(`${mod}:*`);
  return { can, hasModule };
}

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

  const { can, hasModule } = resolveUserAccess();

  const request = (async () => {
    const [channel, teammates, brand, knowledge, fin] = await Promise.all([
      can("settings:messenger")
        ? check(async () => (await channelService.getChannelsByTenant(tenantId)).some((c) => c.isActive))
        : Promise.resolve(false),
      check(async () => {
        const members = await membershipService.getTeammates(tenantId, { limit: 2 });
        if (members.length > 1) return true;
        if (!can("settings:teammates")) return false;
        const pending = await membershipService.getPendingInvitations(tenantId);
        return pending.length > 0;
      }),
      can("settings:general")
        ? check(async () => {
            const brands = await brandService.listBrands();
            const primary = brands.find((b) => b.isDefault) ?? brands[0];
            return !!primary?.logoUrl;
          })
        : Promise.resolve(false),
      hasModule("knowledge")
        ? check(async () => (await knowledgeStatsService.contentCounts()).some((c) => c.totalActive > 0))
        : Promise.resolve(false),
      can("automation:view_settings")
        ? check(async () => hasLiveFinDeployment(await finAiDeploymentService.get({ suppressPlanUpgrade: true })))
        : Promise.resolve(false),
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
  loadedAt: null,
  finUpdate: null,
  load: async (tenantId) => {
    if (!tenantId) return;
    const state = get();
    const sameTenant = state.tenantId === tenantId;
    if (sameTenant && (state.loading ||
      (state.loadedAt !== null && Date.now() - state.loadedAt < CHECKLIST_MAX_AGE_MS))) return;
    const previousFinUpdate = sameTenant ? state.finUpdate : null;
    set((prev) => ({
      tenantId,
      loading: true,
      status: prev.tenantId === tenantId ? prev.status : null,
      loadedAt: sameTenant ? prev.loadedAt : null,
      finUpdate: previousFinUpdate,
    }));
    const status = await fetchStatus(tenantId);
    set((current) => {
      if (current.tenantId !== tenantId) return current;
      // A GET started before a successful PUT must not undo the checklist update.
      const updated = current.finUpdate !== previousFinUpdate ? current.finUpdate : null;
      return {
        status: updated ? { ...status, fin: updated.completed } : status,
        loading: false,
        loadedAt: Date.now(),
      };
    });
  },
  syncFinDeployment: (deployment) => {
    set((current) => {
      if (current.tenantId !== deployment.tenant_id) return current;
      const completed = hasLiveFinDeployment(deployment);
      return {
        finUpdate: { completed },
        status: current.status ? { ...current.status, fin: completed } : null,
      };
    });
  },
}));
