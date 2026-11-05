"use client";

import { useCallback, useEffect, useState } from "react";
import { Alert, Button, Select, Spin, Typography, message } from "antd";
import { ReloadOutlined } from "@ant-design/icons";
import { adminTenantService, type AdminTenantResponse } from "@/services/admin-tenant.service";
import { adminAiEvaluationService } from "@/services/admin-ai-evaluation.service";
import type {
  JudgeCalibration,
  JudgeEnforcementAudit,
  JudgeEnforcementReadiness,
} from "@/services/fin-ai-test-lab.service";
import { ApiError } from "@/services/api";
import { useAdminRole } from "@/hooks/use-admin-role";
import { JudgeEvaluationConsole } from "./judge-evaluation-console";

const { Title, Text } = Typography;

export function AdminAiEvaluationPage() {
  const { isSuperAdmin } = useAdminRole();
  const [tenants, setTenants] = useState<AdminTenantResponse[]>([]);
  const [tenantId, setTenantId] = useState<string>();
  const [calibration, setCalibration] = useState<JudgeCalibration | null>(null);
  const [enforcement, setEnforcement] = useState<JudgeEnforcementReadiness | null>(null);
  const [audit, setAudit] = useState<JudgeEnforcementAudit[]>([]);
  const [loadingTenants, setLoadingTenants] = useState(true);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    adminTenantService.search({ status: "ACTIVE", page: 0, size: 100 })
      .then((page) => {
        if (cancelled) return;
        setTenants(page.content);
        setTenantId((current) => current || page.content[0]?.id);
      })
      .catch(() => {
        if (!cancelled) setError("Could not load active tenants.");
      })
      .finally(() => {
        if (!cancelled) setLoadingTenants(false);
      });
    return () => { cancelled = true; };
  }, []);

  const loadEvaluation = useCallback(async () => {
    if (!tenantId) return;
    setLoading(true);
    setError(null);
    try {
      const [nextCalibration, nextEnforcement, nextAudit] = await Promise.all([
        adminAiEvaluationService.getCalibration(tenantId),
        adminAiEvaluationService.getEnforcement(tenantId),
        adminAiEvaluationService.listAudit(tenantId),
      ]);
      setCalibration(nextCalibration);
      setEnforcement(nextEnforcement);
      setAudit(nextAudit);
    } catch (requestError) {
      setCalibration(null);
      setEnforcement(null);
      setAudit([]);
      setError(requestError instanceof ApiError ? requestError.message : "Could not load AI evaluation evidence.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    const timer = window.setTimeout(() => void loadEvaluation(), 0);
    return () => window.clearTimeout(timer);
  }, [loadEvaluation]);

  const changeMode = async (
    action: "SHADOW_ENFORCED" | "ENFORCED" | "ROLLBACK",
    reason: string,
  ) => {
    if (!tenantId || !isSuperAdmin) return false;
    setLoading(true);
    try {
      const updated = action === "ROLLBACK"
        ? await adminAiEvaluationService.rollback(tenantId, reason)
        : await adminAiEvaluationService.promote(tenantId, action, reason);
      setEnforcement(updated);
      setAudit(await adminAiEvaluationService.listAudit(tenantId));
      message.success("Judge enforcement mode updated.");
      return true;
    } catch (requestError) {
      message.error(requestError instanceof ApiError ? requestError.message : "Could not update Judge enforcement.");
      return false;
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="mx-auto flex w-full max-w-[1500px] flex-col gap-5">
      <header className="flex flex-wrap items-end justify-between gap-4 border-b border-[#27303D] pb-5">
        <div>
          <Title level={3} className="!mb-1 !text-white">AI evaluation operations</Title>
          <Text className="!text-slate-400">
            Inspect Judge calibration, profile identity, and release enforcement for a tenant.
          </Text>
        </div>
        <div className="flex min-w-[320px] items-center gap-2">
          <Select
            showSearch
            optionFilterProp="label"
            loading={loadingTenants}
            value={tenantId}
            onChange={setTenantId}
            placeholder="Select an active tenant"
            className="min-w-0 flex-1"
            options={tenants.map((tenant) => ({ value: tenant.id, label: `${tenant.name} · ${tenant.slug}` }))}
          />
          <Button icon={<ReloadOutlined />} onClick={() => void loadEvaluation()} disabled={!tenantId} loading={loading}>Refresh</Button>
        </div>
      </header>

      {error && <Alert type="error" showIcon title={error} action={<Button size="small" onClick={() => void loadEvaluation()}>Retry</Button>} />}

      {!tenantId && !loadingTenants ? (
        <Alert type="info" showIcon title="No active tenant is available for evaluation." />
      ) : loading && !calibration && !error ? (
        <div className="flex min-h-80 items-center justify-center"><Spin size="large" /></div>
      ) : tenantId ? (
        <JudgeEvaluationConsole
          calibration={calibration}
          enforcement={enforcement}
          audit={audit}
          loading={loading}
          canPromote={isSuperAdmin}
          onRefresh={() => void loadEvaluation()}
          onChange={changeMode}
        />
      ) : null}
    </div>
  );
}
