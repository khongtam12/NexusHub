import { useMemo } from "react";
import { useAuthStore } from "@/stores/auth-store";

type ModulePermission = { access?: string; granted?: unknown };

function parseModules(permissions: string[] | undefined): Record<string, ModulePermission> {
  for (const item of permissions || []) {
    if (typeof item !== "string" || !item.trim().startsWith("{")) continue;
    try {
      const parsed = JSON.parse(item);
      if (parsed && typeof parsed === "object") return parsed as Record<string, ModulePermission>;
    } catch {
      return {};
    }
  }
  return {};
}

function allows(role: string, reports: ModulePermission | undefined, key: string): boolean {
  if (role === "OWNER") return true;
  if (!reports) return role === "ADMIN";
  const access = (reports.access || "").toUpperCase();
  if (access === "ALL" || access === "FULL") return true;
  if (access === "SOME" && Array.isArray(reports.granted)) return reports.granted.includes(key);
  return false;
}

export function useReportAccess() {
  const role = useAuthStore((state) => (state.user?.tenantRole || "").toUpperCase());
  const permissions = useAuthStore((state) => state.user?.permissions);

  return useMemo(() => {
    const reports = parseModules(permissions).reports;
    const canViewReports = allows(role, reports, "reports:access");
    const canExportCsv = canViewReports && allows(role, reports, "reports:export_csv");
    return { canViewReports, canExportCsv };
  }, [role, permissions]);
}
