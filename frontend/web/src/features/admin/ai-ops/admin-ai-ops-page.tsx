"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import { Select } from "antd";
import { ArrowUpRight } from "lucide-react";
import { toast } from "@/components/ui/toast";
import {
  adminAiEvaluationService,
  type TraceLookupItem,
} from "@/services/admin-ai-evaluation.service";
import { adminTenantService, type AdminTenantResponse } from "@/services/admin-tenant.service";
import { ApiError } from "@/services/api";
import { useAdminRole } from "@/hooks/use-admin-role";
import type { SearchMode, TraceSpanItem } from "./ai-ops-utils";
import { KnowledgeSyncPanel } from "./components/knowledge-sync-panel";
import { TraceLookupPanel } from "./components/trace-lookup-panel";
import { RecentTurnsTable } from "./components/recent-turns-table";
import { TraceSpansPanel } from "./components/trace-spans-panel";

export function AdminAiOpsPage() {
  const { isSuperAdmin } = useAdminRole();
  const spansSectionRef = useRef<HTMLElement | null>(null);

  const [tenants, setTenants] = useState<AdminTenantResponse[]>([]);
  const [loadingTenants, setLoadingTenants] = useState(true);
  const [tenantId, setTenantId] = useState<string>("");

  const [resyncing, setResyncing] = useState(false);
  const [lastResyncInfo, setLastResyncInfo] = useState<{ at: string; summary: string } | null>(
    null,
  );

  const [searchMode, setSearchMode] = useState<SearchMode>("conversation");
  const [searchInput, setSearchInput] = useState("");
  const [isFilteredSearch, setIsFilteredSearch] = useState(false);
  const [loadingTurns, setLoadingTurns] = useState(false);
  const [turns, setTurns] = useState<TraceLookupItem[]>([]);
  const [lookupError, setLookupError] = useState<string | null>(null);

  const [selectedTraceId, setSelectedTraceId] = useState<string>("");
  const [selectedTraceTenantId, setSelectedTraceTenantId] = useState<string | undefined>(undefined);
  const [includePayload, setIncludePayload] = useState(false);
  const [loadingSpans, setLoadingSpans] = useState(false);
  const [traceSpans, setTraceSpans] = useState<TraceSpanItem[]>([]);
  const [spanError, setSpanError] = useState<string | null>(null);

  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    adminTenantService
      .search({ size: 100 })
      .then((page) => {
        if (cancelled) return;
        setTenants(page.content);
        if (page.content[0]) {
          setTenantId(page.content[0].id);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          toast.error(err instanceof ApiError ? err.message : "Couldn't load the workspace list");
        }
      })
      .finally(() => {
        if (!cancelled) setLoadingTenants(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const loadRecentTurns = useCallback(async (targetTenantId: string) => {
    try {
      setLoadingTurns(true);
      setLookupError(null);
      setIsFilteredSearch(false);
      const results = await adminAiEvaluationService.lookupTraces({
        tenantId: targetTenantId || undefined,
      });
      setTurns(results);
    } catch (err) {
      setTurns([]);
      setLookupError(
        err instanceof ApiError ? err.message : "Couldn't load recent AI turns",
      );
    } finally {
      setLoadingTurns(false);
    }
  }, []);

  useEffect(() => {
    if (loadingTenants) return;
    const timer = window.setTimeout(() => {
      void loadRecentTurns(tenantId);
    }, 0);
    return () => window.clearTimeout(timer);
  }, [tenantId, loadingTenants, loadRecentTurns]);

  const handleCopy = (e: React.MouseEvent, key: string, value: string, label: string) => {
    e.stopPropagation();
    void navigator.clipboard.writeText(value);
    setCopiedKey(key);
    toast.success(`Copied ${label}`);
    window.setTimeout(() => {
      setCopiedKey((prev) => (prev === key ? null : prev));
    }, 1500);
  };

  const handleConfirmResync = async () => {
    if (!tenantId) return;
    try {
      setResyncing(true);
      const res = await adminAiEvaluationService.triggerKnowledgeResync(tenantId);
      const detail =
        res.result && typeof res.result === "object"
          ? JSON.stringify(res.result)
          : "Request added to the sync queue";
      setLastResyncInfo({
        at: new Date().toLocaleTimeString("vi-VN"),
        summary: detail.length > 120 ? `${detail.slice(0, 120)}...` : detail,
      });
      toast.success("Knowledge base resync started");
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Sync failed. Please try again.");
    } finally {
      setResyncing(false);
    }
  };

  useEffect(() => {
    if (!selectedTraceId) return;
    const timer = window.setTimeout(() => {
      spansSectionRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
    }, 80);
    return () => window.clearTimeout(timer);
  }, [selectedTraceId]);

  const fetchTraceDetails = useCallback(
    async (targetTraceId: string, overrideTenantId?: string, withPayload = false) => {
      const cleaned = (targetTraceId ?? "").trim();
      if (!cleaned) {
        toast.error("This turn has no Trace ID");
        return;
      }
      const effectiveTenantId = overrideTenantId ?? (tenantId || undefined);
      setSelectedTraceId(cleaned);
      setSelectedTraceTenantId(effectiveTenantId);
      setIncludePayload(withPayload);
      setSpanError(null);
      setLoadingSpans(true);
      try {
        const spans = (await adminAiEvaluationService.getTraceDetails(
          effectiveTenantId,
          cleaned,
          withPayload,
        )) as TraceSpanItem[];
        setTraceSpans(spans);
        if (!spans.length) {
          setSpanError("No steps found for this Trace ID.");
        }
      } catch (err) {
        setTraceSpans([]);
        setSpanError(err instanceof ApiError ? err.message : "Couldn't load trace details");
      } finally {
        setLoadingSpans(false);
      }
    },
    [tenantId],
  );

  const handleSearch = async () => {
    const query = searchInput.trim();
    if (!query) {
      toast.error("Enter an ID to look up");
      return;
    }

    if (searchMode === "trace") {
      await fetchTraceDetails(query);
      return;
    }

    try {
      setLoadingTurns(true);
      setLookupError(null);
      setIsFilteredSearch(true);
      setSelectedTraceId("");
      setTraceSpans([]);
      setSpanError(null);
      const results = await adminAiEvaluationService.lookupTraces({
        tenantId: tenantId || undefined,
        conversationId: searchMode === "conversation" ? query : undefined,
        messageId: searchMode === "message" ? query : undefined,
      });
      setTurns(results);
      if (!results.length) {
        setLookupError(
          `No AI turns match the ${
            searchMode === "conversation" ? "Conversation ID" : "Message ID"
          } you entered.`,
        );
      }
    } catch (err) {
      setTurns([]);
      setLookupError(err instanceof ApiError ? err.message : "Lookup failed");
    } finally {
      setLoadingTurns(false);
    }
  };

  const handleResetSearch = () => {
    setSearchInput("");
    setSelectedTraceId("");
    setTraceSpans([]);
    setSpanError(null);
    void loadRecentTurns(tenantId);
  };

  const currentTenant = tenants.find((t) => t.id === tenantId);

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8]">AI operations</h1>
          <p className="mt-0.5 text-xs text-[#9BA3B2]">
            Sync the knowledge base and monitor technical metadata for Fin AI turns
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <span className="text-xs text-[#9BA3B2]">Workspace:</span>
          <Select
            showSearch
            optionFilterProp="label"
            loading={loadingTenants}
            value={tenantId}
            onChange={(val) => {
              setTenantId(val);
              setSearchInput("");
              setSelectedTraceId("");
              setTraceSpans([]);
              setSpanError(null);
              setLastResyncInfo(null);
            }}
            placeholder="Choose a workspace"
            className="w-64 sm:!w-72"
            options={[
              { value: "", label: "All workspaces" },
              ...tenants.map((t) => ({ value: t.id, label: `${t.name} (${t.slug})` })),
            ]}
          />
          {currentTenant && (
            <Link
              href={`/admin/tenants/${currentTenant.id}`}
              className="inline-flex h-8 items-center gap-1 rounded-lg border border-white/[0.1] bg-[#141720] px-2.5 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.06]"
            >
              Tenant details
              <ArrowUpRight className="h-3.5 w-3.5" />
            </Link>
          )}
        </div>
      </div>

      {/* Top 2-column operational panels */}
      <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
        <KnowledgeSyncPanel
          currentTenant={currentTenant}
          tenantId={tenantId}
          isSuperAdmin={isSuperAdmin}
          resyncing={resyncing}
          lastResyncInfo={lastResyncInfo}
          onConfirmResync={handleConfirmResync}
        />

        <TraceLookupPanel
          searchMode={searchMode}
          searchInput={searchInput}
          isFilteredSearch={isFilteredSearch}
          searching={loadingTurns || loadingSpans}
          lookupError={lookupError}
          onModeChange={(mode) => {
            setSearchMode(mode);
            setLookupError(null);
          }}
          onInputChange={setSearchInput}
          onSearch={() => void handleSearch()}
          onReset={handleResetSearch}
        />
      </div>

      <RecentTurnsTable
        turns={turns}
        loading={loadingTurns}
        isFilteredSearch={isFilteredSearch}
        selectedTraceId={selectedTraceId}
        copiedKey={copiedKey}
        onRefresh={() => void loadRecentTurns(tenantId)}
        onCopy={handleCopy}
        onSelectTrace={(traceId, rowTenantId) => void fetchTraceDetails(traceId, rowTenantId)}
      />

      {(selectedTraceId || loadingSpans || spanError) && (
        <TraceSpansPanel
          ref={spansSectionRef}
          selectedTraceId={selectedTraceId}
          spans={traceSpans}
          loading={loadingSpans}
          error={spanError}
          isSuperAdmin={isSuperAdmin}
          showDebugPayload={includePayload}
          copiedKey={copiedKey}
          onCopy={handleCopy}
          onToggleDebugPayload={() => {
            if (!selectedTraceId) return;
            void fetchTraceDetails(selectedTraceId, selectedTraceTenantId, !includePayload);
          }}
          onClose={() => {
            setSelectedTraceId("");
            setSelectedTraceTenantId(undefined);
            setIncludePayload(false);
            setTraceSpans([]);
            setSpanError(null);
          }}
        />
      )}
    </div>
  );
}
