"use client";

import React, { useState, useEffect, useCallback, useRef } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { conversationService, TeamInboxDetail } from "@/services/conversation.service";
import { TeamInboxList } from "./team-inbox-list";
import { TeamInboxFormView } from "./team-inbox-form-view";
import { DeactivateInboxModal } from "./deactivate-inbox-modal";
import { PlusOutlined, CheckCircleOutlined, LockOutlined } from "@ant-design/icons";
import { SettingsIcon } from "../ui/settings-icon";
import { useRouter } from "next/navigation";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";
import { toast } from "@/components/ui/toast";
import { getActionErrorFeedback } from "@/lib/action-error";
import { usePermissions } from "@/hooks/use-permissions";

const PAGE_SIZE = 6;
const SEARCH_DEBOUNCE_MS = 400;

export function TeamInboxSettings() {
  const router = useRouter();
  const plan = useSubscriptionEntitlements();
  const { hasPermission } = usePermissions();
  const canManageTeams = hasPermission("settings:teams");
  const user = useAuthStore((state) => state.user);
  const tenantId =
    user?.lastActiveTenantId ||
    (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");

  // View Mode: 'LIST' | 'CREATE' | 'EDIT'
  const [viewMode, setViewMode] = useState<"LIST" | "CREATE" | "EDIT">("LIST");
  const [editingInbox, setEditingInbox] = useState<TeamInboxDetail | null>(null);

  // Inboxes Data & Pagination State
  const [inboxes, setInboxes] = useState<TeamInboxDetail[]>([]);
  const [totalItems, setTotalItems] = useState(0);
  const [activeInboxCount, setActiveInboxCount] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [currentPage, setCurrentPage] = useState(0);
  const [isLoading, setIsLoading] = useState(true);

  // Status Filter: "ACTIVE" | "ARCHIVED" | "ALL"
  const [statusFilter, setStatusFilter] = useState<"ACTIVE" | "ARCHIVED" | "ALL">("ACTIVE");

  // Deactivate Modal Target
  const [deactivatingInbox, setDeactivatingInbox] = useState<TeamInboxDetail | null>(null);

  // Search State with Backend Debounce
  const [searchQuery, setSearchQuery] = useState("");
  const searchQueryRef = useRef("");
  const debounceTimerRef = useRef<NodeJS.Timeout | null>(null);

  // Toast State
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  const showToast = (msg: string) => {
    setToastMessage(msg);
    setTimeout(() => setToastMessage(null), 3500);
  };

  // Fetch inboxes with Backend Pagination, Search, and Status Filter
  const loadInboxes = useCallback(
    async (page = 0, query = "", status: "ACTIVE" | "ARCHIVED" | "ALL" = statusFilter) => {
      if (!tenantId) {
        setInboxes([]);
        setTotalItems(0);
        setTotalPages(0);
        setIsLoading(false);
        return;
      }

      try {
        setIsLoading(true);
        const res = await conversationService.getDetailedInboxesByTenantPaged(tenantId, {
          query: query.trim(),
          status: status,
          page: page,
          size: PAGE_SIZE,
        });

        const items = res.items || [];
        const filteredItems =
          status === "ACTIVE"
            ? items.filter((i) => !Boolean(i.isArchived || i.archived))
            : status === "ARCHIVED"
            ? items.filter((i) => Boolean(i.isArchived || i.archived))
            : items;

        setInboxes(filteredItems);
        setTotalItems(res.totalItems !== undefined && res.totalItems > 0 ? res.totalItems : filteredItems.length);
        if (status === "ACTIVE") {
          setActiveInboxCount(res.totalItems !== undefined && res.totalItems > 0 ? res.totalItems : filteredItems.length);
        }
        setTotalPages(res.totalPages || (filteredItems.length > 0 ? 1 : 0));
        setCurrentPage(res.page || 0);
      } catch (err) {
        console.error("Failed to load detailed team inboxes paged:", err);
        try {
          const fallbackData = await conversationService.getDetailedInboxesByTenant(tenantId);
          const filteredFallback =
            status === "ACTIVE"
              ? (fallbackData || []).filter((i) => !Boolean(i.isArchived || i.archived))
              : status === "ARCHIVED"
              ? (fallbackData || []).filter((i) => Boolean(i.isArchived || i.archived))
              : fallbackData || [];
          setInboxes(filteredFallback);
          setTotalItems(filteredFallback.length);
          if (status === "ACTIVE") setActiveInboxCount(filteredFallback.length);
          setTotalPages(filteredFallback.length > 0 ? 1 : 0);
          setCurrentPage(0);
        } catch {
          showToast("Failed to load team inboxes list.");
        }
      } finally {
        setIsLoading(false);
      }
    },
    [tenantId, statusFilter]
  );

  // Initial load or when statusFilter changes
  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadInboxes(0, searchQueryRef.current, statusFilter);
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadInboxes, statusFilter]);

  // Handle Search input change with debounce
  const handleSearchChange = (val: string) => {
    setSearchQuery(val);
    searchQueryRef.current = val;
    if (debounceTimerRef.current) {
      clearTimeout(debounceTimerRef.current);
    }
    debounceTimerRef.current = setTimeout(() => {
      loadInboxes(0, val, statusFilter);
    }, SEARCH_DEBOUNCE_MS);
  };

  // Handle Page Change
  const handlePageChange = (page: number) => {
    loadInboxes(page, searchQuery, statusFilter);
  };

  // Handle Status Filter Change
  const handleStatusFilterChange = (status: "ACTIVE" | "ARCHIVED" | "ALL") => {
    setStatusFilter(status);
  };

  // Handle Reactivate Inbox directly
  const handleReactivateInbox = async (inbox: TeamInboxDetail) => {
    if (!plan.canAddWithinQuota("MAX_TEAM_INBOXES", activeInboxCount)) {
      window.dispatchEvent(
        new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
          detail: { requirementKey: "MAX_TEAM_INBOXES" },
        }),
      );
      return;
    }
    try {
      await conversationService.toggleInboxStatus(inbox.id, { isArchived: false });
      showToast(`Inbox "${inbox.name}" has been reactivated.`);
      loadInboxes(currentPage, searchQuery, statusFilter);
    } catch (err: unknown) {
      console.error("Failed to reactivate inbox:", err);
      const feedback = getActionErrorFeedback(err, "Could not reactivate this inbox. Try again.");
      toast.error(feedback.message);
    }
  };

  const handleDeactivateSuccess = () => {
    showToast("Inbox deactivated successfully.");
    loadInboxes(currentPage, searchQuery, statusFilter);
  };

  const handleStartCreate = () => {
    if (plan.loading || isLoading) return;
    if (!plan.canAddWithinQuota("MAX_TEAM_INBOXES", activeInboxCount)) {
      window.dispatchEvent(
        new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
          detail: { requirementKey: "MAX_TEAM_INBOXES" },
        }),
      );
      return;
    }
    setEditingInbox(null);
    setViewMode("CREATE");
  };

  const canCreateInbox = !plan.loading && !isLoading
    && plan.canAddWithinQuota("MAX_TEAM_INBOXES", activeInboxCount);

  const handleStartEdit = (inbox: TeamInboxDetail) => {
    setEditingInbox(inbox);
    setViewMode("EDIT");
  };

  const handleFormSuccess = (message: string) => {
    showToast(message);
    setEditingInbox(null);
    setViewMode("LIST");
    loadInboxes(0, "");
  };

  const handleBackToList = () => {
    setEditingInbox(null);
    setViewMode("LIST");
  };

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* Toast Notification */}
      {toastMessage && (
        <div className="fixed top-6 right-6 z-50 flex items-center gap-2.5 rounded-xl border border-emerald-500/30 bg-[#121c17] px-4 py-3 text-xs font-semibold text-emerald-300 shadow-2xl animate-fade-in">
          <CheckCircleOutlined className="text-emerald-400 text-sm" />
          <span>{toastMessage}</span>
        </div>
      )}

      {/* Top Header Bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon name="team-inbox" className="h-4.5 w-4.5 text-white" />
          </span>
          {viewMode === "LIST" ? (
            <div>
              <h1 className="text-lg font-bold text-white tracking-tight">Team inboxes</h1>
              <p className="text-xs text-slate-400 hidden sm:block">
                Manage team inboxes, member permissions, and conversation routing algorithms.
              </p>
            </div>
          ) : (
            <div className="flex items-center gap-2 text-sm">
              <button
                type="button"
                onClick={handleBackToList}
                className="text-slate-400 hover:text-white transition font-medium"
              >
                Team inboxes
              </button>
              <span className="text-slate-600 font-normal">›</span>
              <span className="font-semibold text-white">
                {viewMode === "CREATE" ? "New team inbox" : `Edit ${editingInbox?.name || "inbox"}`}
              </span>
            </div>
          )}
        </div>

        {/* Action Controls on Header */}
        <div className="flex items-center gap-2.5">
          {viewMode === "LIST" ? (
            canManageTeams && (
              <button
                type="button"
                onClick={handleStartCreate}
                title={canCreateInbox ? "Create a team inbox" : "Your plan's team inbox limit has been reached"}
                className={`flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold transition cursor-pointer ${
                  canCreateInbox
                    ? "bg-indigo-600 text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/20"
                    : "border border-white/15 bg-white/5 text-slate-200 hover:bg-white/10 hover:text-white"
                }`}
              >
                <PlusOutlined className="text-xs" />
                <span>New team inbox</span>
                {!canCreateInbox && <LockOutlined className="text-[11px]" />}
              </button>
            )
          ) : (
            <button
              type="button"
              onClick={handleBackToList}
              className="flex items-center rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-medium text-slate-300 hover:bg-white/10 hover:text-white transition cursor-pointer"
            >
              Back to inboxes
            </button>
          )}
        </div>
      </div>

      {/* Main Content Area */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6">
        {!canManageTeams && (
          <div className="rounded-xl border border-amber-500/20 bg-amber-500/10 px-4 py-3 text-xs text-amber-200">
            You have read-only access to Team Inboxes. Ask an admin to grant{" "}
            <strong className="text-amber-100">Settings → Can manage teams</strong> to create or edit team inboxes.
          </div>
        )}
        {viewMode === "LIST" ? (
          <TeamInboxList
            inboxes={inboxes}
            totalItems={totalItems}
            totalPages={totalPages}
            currentPage={currentPage}
            pageSize={PAGE_SIZE}
            searchQuery={searchQuery}
            onSearchChange={handleSearchChange}
            onPageChange={handlePageChange}
            statusFilter={statusFilter}
            onStatusFilterChange={handleStatusFilterChange}
            isLoading={isLoading}
            onCreateNew={canManageTeams ? handleStartCreate : () => toast.error("Requires 'Settings → Can manage teams' permission")}
            onEditInbox={canManageTeams ? handleStartEdit : () => toast.error("Requires 'Settings → Can manage teams' permission")}
            onDeactivateInbox={canManageTeams ? (inbox) => setDeactivatingInbox(inbox) : undefined}
            onReactivateInbox={canManageTeams ? handleReactivateInbox : undefined}
          />
        ) : (
          <TeamInboxFormView
            key={viewMode === "EDIT" ? `edit-${editingInbox?.id}` : "create"}
            mode={viewMode}
            initialInbox={editingInbox}
            onBack={handleBackToList}
            onSuccess={handleFormSuccess}
          />
        )}
      </div>

      {/* Deactivate Inbox Confirmation & Transfer Modal */}
      <DeactivateInboxModal
        isOpen={deactivatingInbox !== null}
        inbox={deactivatingInbox}
        onClose={() => setDeactivatingInbox(null)}
        onSuccess={handleDeactivateSuccess}
      />
    </div>
  );
}
