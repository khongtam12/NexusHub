"use client";

import { useEffect, useState, useRef, useMemo, useCallback } from "react";
import Link from "next/link";
import {
  ConversationDetailItem,
  ConversationListItem,
  conversationService,
  TeamInboxItem,
  TeamInboxMemberItem,
} from "@/services/conversation.service";
import { membershipService, Teammate } from "@/services/membership.service";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import {
  InboxOutlined,
  DownOutlined,
  CopyOutlined,
  CheckOutlined,
  UserOutlined,
  SlidersOutlined,
  IdcardOutlined,
  ClockCircleOutlined,
  TagOutlined,
  HistoryOutlined,
  FileTextOutlined,
  MailOutlined,
  PhoneOutlined,
  LinkOutlined,
  InfoCircleOutlined,
  RobotOutlined,
  SendOutlined,
  EditOutlined,
} from "@ant-design/icons";
import { useAuthStore } from "@/stores/auth-store";
import { messageService } from "@/services/message.service";
import { brandService, BrandResponse } from "@/services/brand.service";
import { AssigneePopover } from "./assignee-popover";
import { InboxConversationTopics } from "./details/inbox-conversation-topics";
import { InboxRecentConversations } from "./details/inbox-recent-conversations";
import { InboxUserNotes } from "./details/inbox-user-notes";
import { InboxConversationSla } from "./details/inbox-conversation-sla";
import { InboxConversationTicket } from "./details/inbox-conversation-ticket";
import { InboxCompanyPicker } from "./details/inbox-company-picker";
import { InboxContactEditModal } from "./details/inbox-contact-edit-modal";
import { InboxCopilotTab } from "./details/inbox-copilot-tab";

interface InboxDetailsSidebarProps {
  detailsTab: "details" | "copilot";
  onSelectTab: (tab: "details" | "copilot") => void;
  selectedConversation: ConversationDetailItem | null;
  currentUserId?: string;
  tenantId?: string;
  onAssignAgent?: (agentId: string | null) => void;
  style?: React.CSSProperties;
  className?: string;
  onMouseDownResize?: (e: React.MouseEvent) => void;
  onChangeTeamInbox?: (inboxId: string) => void | Promise<unknown>;
  onSelectConversation?: (conversation: ConversationListItem) => void;
  onInsertCopilotDraft?: (text: string) => void;
  onSelectCopilotMessage?: (id: string) => void;
}

export function InboxDetailsSidebar({
  detailsTab,
  onSelectTab,
  selectedConversation,
  currentUserId,
  tenantId,
  onAssignAgent,
  style,
  className = "",
  onMouseDownResize,
  onChangeTeamInbox,
  onSelectConversation,
  onInsertCopilotDraft,
  onSelectCopilotMessage,
}: InboxDetailsSidebarProps) {
  const { can, canAccessRoute, copilotEnabled } = usePermissions();
  const canReassignOwnership = can(PERMISSIONS.inbox.reassignOwnership);
  const canViewContacts = canAccessRoute("/dashboard/contacts");
  const [teammates, setTeammates] = useState<Teammate[]>([]);
  const [isAssigning, setIsAssigning] = useState(false);
  const [isAssignMenuOpen, setIsAssignMenuOpen] = useState(false);
  const [isTeamInboxMenuOpen, setIsTeamInboxMenuOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxItem[]>([]);
  const [isChangingInbox, setIsChangingInbox] = useState(false);
  // Section Accordion State
  const [openSections, setOpenSections] = useState<Record<string, boolean>>({
    attributes: true,
    sla: true,
    ticket: true,
    userData: true,
    recentConversations: false,
    userNotes: false,
  });
  const [isEditContactModalOpen, setIsEditContactModalOpen] = useState(false);
  const [localContactInfo, setLocalContactInfo] = useState<{
    name?: string;
    email?: string;
    phone?: string;
  }>({});

  useEffect(() => {
    setLocalContactInfo({
      name: selectedConversation?.contactName,
      email: selectedConversation?.contactEmail,
      phone: selectedConversation?.contactPhone,
    });
  }, [
    selectedConversation?.id,
    selectedConversation?.contactName,
    selectedConversation?.contactEmail,
    selectedConversation?.contactPhone,
  ]);

  const [copiedField, setCopiedField] = useState<string | null>(null);
  const handleCopy = useCallback((text: string, fieldKey: string) => {
    if (!text) return;
    navigator.clipboard.writeText(text);
    setCopiedField(fieldKey);
    setTimeout(() => {
      setCopiedField((curr) => (curr === fieldKey ? null : curr));
    }, 2000);
  }, []);
  const user = useAuthStore((s) => s.user);
  const menuRef = useRef<HTMLDivElement>(null);
  const teamInboxMenuRef = useRef<HTMLDivElement>(null);
  const assignBtnRef = useRef<HTMLButtonElement>(null);
  const teamInboxBtnRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (tenantId) {
      membershipService
        .getTeammates(tenantId, { limit: 100 })
        .then((res) => {
          setTeammates(res || []);
        })
        .catch((err) => {
          console.error("Error fetching teammates:", err);
        });
    }
  }, [tenantId]);

  const [brands, setBrands] = useState<BrandResponse[]>([]);

  useEffect(() => {
    if (tenantId) {
      brandService
        .listBrands(true)
        .then(setBrands)
        .catch((err) => {
          console.error("Error fetching brands:", err);
        });
    }
  }, [tenantId]);

  // Click outside listener cho Assign Popover Menu & Team Inbox Dropdown Menu
  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      const target = event.target as Node;
      if (
        menuRef.current &&
        !menuRef.current.contains(target) &&
        !assignBtnRef.current?.contains(target)
      ) {
        setIsAssignMenuOpen(false);
      }
      if (
        teamInboxMenuRef.current &&
        !teamInboxMenuRef.current.contains(target) &&
        !teamInboxBtnRef.current?.contains(target)
      ) {
        setIsTeamInboxMenuOpen(false);
      }
    };
    if (isAssignMenuOpen || isTeamInboxMenuOpen) {
      document.addEventListener("mousedown", handleClickOutside);
    }
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
    };
  }, [isAssignMenuOpen, isTeamInboxMenuOpen]);

  useEffect(() => {
    if (tenantId) {
      conversationService
        .getInboxesByTenant(tenantId)
        .then((res) => {
          setTeamInboxes(res || []);
        })
        .catch((err) => {
          console.error("Error fetching team inboxes:", err);
        });
    }
  }, [tenantId]);

  const toggleSection = useCallback((sectionKey: string) => {
    setOpenSections((prev) => ({ ...prev, [sectionKey]: !prev[sectionKey] }));
  }, []);

  const handleSelectAgent = useCallback(
    async (agentId: string | null) => {
      if (!onAssignAgent) return;
      setIsAssigning(true);
      await onAssignAgent(agentId);
      setIsAssigning(false);
      setIsAssignMenuOpen(false);
    },
    [onAssignAgent],
  );

  const [inboxMemberIds, setInboxMemberIds] = useState<Set<string>>(new Set());
  const [inboxMembers, setInboxMembers] = useState<TeamInboxMemberItem[]>([]);

  const currentInboxId = selectedConversation?.inboxId;
  const currentInboxName = selectedConversation?.inboxName || "No team inbox";
  const activeMemberId = user?.agentId || currentUserId || user?.id;
  const handleSelectTeamInbox = useCallback(
    async (inboxId: string) => {
      if (!onChangeTeamInbox || !inboxId || inboxId === currentInboxId) return;
      setIsChangingInbox(true);
      try {
        await onChangeTeamInbox(inboxId);
      } finally {
        setIsChangingInbox(false);
      }
    },
    [onChangeTeamInbox, currentInboxId],
  );
  // Nạp danh sách thành viên thuộc hòm thư hiện tại của cuộc trò chuyện
  useEffect(() => {
    if (currentInboxId) {
      conversationService
        .getMembersByInboxId(currentInboxId, activeMemberId)
        .then((members) => {
          setInboxMembers(members || []);
          const ids = new Set((members || []).map((m) => m.memberId));
          setInboxMemberIds(ids);
        })
        .catch((err) => {
          console.error("Error fetching team inbox members:", err);
          setInboxMembers([]);
          setInboxMemberIds(new Set());
        });
    } else {
      setInboxMembers([]);
      setInboxMemberIds(new Set());
    }
  }, [currentInboxId, activeMemberId, selectedConversation]);

  const currentAgentId = user?.agentId || activeMemberId || currentUserId;

  // Kiểm tra vai trò của User trong hòm thư này theo agentId (roleInInbox: MANAGER hay AGENT)
  const currentUserInboxMember = inboxMembers.find(
    (m) =>
      m.memberId === currentAgentId ||
      m.memberId === user?.agentId ||
      m.memberId === currentUserId,
  );
  const isInboxManager = currentUserInboxMember?.roleInInbox === "MANAGER";
  const canReassignAcrossWorkspace = canReassignOwnership;

  // CHỈ Owner/Admin Workspace HOẶC Manager của Team Inbox này mới có quyền gán ca cho đồng nghiệp khác
  const isManagerOrAdmin = canReassignAcrossWorkspace || isInboxManager;

  const isDetailLoaded = Boolean(
    selectedConversation?.channelStatus ||
    selectedConversation?.emailChannelStatus,
  );
  const conversationBrand = isDetailLoaded
    ? brands.find((brand) => brand.id === selectedConversation?.brandId) ||
      brands.find((brand) => brand.isDefault)
    : undefined;

  const currentAssignedId = selectedConversation?.assignedAgentId;
  const currentAssignedTeammate = teammates.find(
    (t) => t.userId === currentAssignedId || t.id === currentAssignedId,
  );
  const currentUserTeammate = teammates.find(
    (t) =>
      t.userId === currentAgentId ||
      t.id === currentAgentId ||
      t.userId === currentUserId,
  );
  const currentUserName = currentUserTeammate?.name || "You";
  const currentUserAvatar = currentUserTeammate?.avatarUrl;

  // Debounced search query cho Server Search (300ms)
  const [debouncedSearchQuery, setDebouncedSearchQuery] = useState("");
  const [searchResultsTeammates, setSearchResultsTeammates] = useState<
    Teammate[]
  >([]);

  useEffect(() => {
    const handler = setTimeout(() => {
      setDebouncedSearchQuery(searchQuery);
    }, 300);
    return () => clearTimeout(handler);
  }, [searchQuery]);

  const [isSearchingTeammates, setIsSearchingTeammates] = useState(false);

  // Thực thi Server Search khi Owner/Admin nhập từ khóa tìm kiếm (Tên hoặc Email)
  useEffect(() => {
    if (
      tenantId &&
      canReassignOwnership &&
      debouncedSearchQuery.trim().length > 0
    ) {
      setIsSearchingTeammates(true);
      membershipService
        .getTeammates(tenantId, {
          query: debouncedSearchQuery.trim(),
          limit: 10,
        })
        .then((res) => {
          setSearchResultsTeammates(res || []);
        })
        .catch((err) => {
          console.error("Failed to search teammates from server:", err);
        })
        .finally(() => {
          setIsSearchingTeammates(false);
        });
    } else {
      setSearchResultsTeammates([]);
      setIsSearchingTeammates(false);
    }
  }, [tenantId, debouncedSearchQuery, canReassignOwnership]);

  // NHÓM 1: Thành viên thuộc Inbox hiện tại (Lấy 100% từ API hòm thư chuyên biệt, tự lọc theo từ khóa nếu có)
  const currentInboxTeammates = useMemo(() => {
    if (!searchQuery.trim()) {
      return inboxMembers;
    }
    const q = searchQuery.trim().toLowerCase();
    return inboxMembers.filter((m) => {
      const name = (m.name || m.email || "").toLowerCase();
      const email = (m.email || "").toLowerCase();
      return name.includes(q) || email.includes(q);
    });
  }, [inboxMembers, searchQuery]);

  // NHÓM 2: Đồng nghiệp ngoài Hòm thư từ Server Search (Chỉ hiển thị cho Owner/Admin khi nhập từ khóa)
  const otherWorkspaceTeammates = useMemo(() => {
    if (!debouncedSearchQuery.trim()) return [];
    return searchResultsTeammates.filter((t) => {
      const teammateId = t.agentId || t.userId || t.id;
      return (
        !inboxMemberIds.has(teammateId) &&
        !inboxMemberIds.has(t.id) &&
        !inboxMemberIds.has(t.userId)
      );
    });
  }, [searchResultsTeammates, inboxMemberIds, debouncedSearchQuery]);

  return (
    <section
      style={style}
      className={`flex flex-col bg-[#11151E] text-slate-200 text-xs overflow-y-auto border-l border-white/[0.06] relative ${className}`}
    >
      {/* Absolute Drag Handle on Left Edge với Trợ năng ARIA */}
      {onMouseDownResize && (
        <div
          role="separator"
          aria-orientation="vertical"
          tabIndex={0}
          aria-label="Resize details panel"
          aria-valuenow={typeof style?.width === "number" ? style.width : 296}
          aria-valuemin={200}
          aria-valuemax={600}
          onMouseDown={onMouseDownResize}
          className="absolute top-0 bottom-0 left-0 w-1.5 hover:w-2 bg-transparent hover:bg-blue-500/70 active:bg-blue-500 cursor-col-resize transition-all z-40 group flex items-center justify-center -ml-0.5 focus:outline-none focus:bg-blue-500"
          title="Drag to resize"
        >
          <div className="w-0.5 h-8 bg-slate-600/50 group-hover:bg-white rounded-full transition" />
        </div>
      )}
      {/* Header Tabs */}
      <div className="sticky top-0 z-10 flex items-center justify-between px-3.5 pt-3 pb-2 border-b border-white/[0.06] bg-[#11151E]/95 backdrop-blur-xs shrink-0">
        <div className="flex items-center gap-4 text-xs font-medium">
          <button
            onClick={() => onSelectTab("details")}
            className={[
              "flex items-center gap-1.5 pb-1 border-b-2 transition cursor-pointer",
              detailsTab === "details"
                ? "border-blue-400 text-slate-100 font-semibold"
                : "border-transparent text-slate-400 hover:text-slate-200",
            ].join(" ")}
          >
            <InfoCircleOutlined className="text-xs" />
            <span>Details</span>
          </button>

          <button
            onClick={() => onSelectTab("copilot")}
            className={[
              "flex items-center gap-1.5 pb-1 border-b-2 transition cursor-pointer",
              detailsTab === "copilot"
                ? "border-blue-400 text-slate-100 font-semibold"
                : "border-transparent text-slate-400 hover:text-slate-200",
            ].join(" ")}
          >
            <RobotOutlined className="text-xs" />
            <span>Copilot</span>
          </button>
        </div>
      </div>

      {detailsTab === "details" ? (
        !selectedConversation ? (
          <div className="flex flex-1 items-center justify-center px-6 py-12 text-center">
            <p className="text-xs text-slate-500">No conversation selected</p>
          </div>
        ) : (
          <div className="divide-y divide-white/[0.06]">
            {/* 1. Routing: Assignee & Team Inbox */}
            <div className="px-3.5 py-3 space-y-2 relative">
              <div className="grid grid-cols-[80px_1fr] items-center gap-2 text-[11px]">
                <span className="text-slate-400">Assignee</span>
                <button
                  ref={assignBtnRef}
                  type="button"
                  onClick={() => {
                    setIsAssignMenuOpen((prev) => !prev);
                    setIsTeamInboxMenuOpen(false);
                  }}
                  className="flex w-full items-center justify-between gap-1.5 px-2.5 py-1.5 bg-white/[0.03] hover:bg-white/[0.07] rounded-md border border-white/[0.08] transition text-slate-200 font-medium cursor-pointer min-w-0"
                >
                  <span className="flex items-center gap-1.5 min-w-0">
                    {currentAssignedId ? (
                      <>
                        <span className="h-4 w-4 shrink-0 rounded-full bg-blue-600/80 text-[9px] font-bold flex items-center justify-center text-white">
                          {currentAssignedTeammate?.name
                            ?.substring(0, 1)
                            .toUpperCase() || "A"}
                        </span>
                        <span className="truncate">
                          {currentAssignedTeammate?.name || "Assigned Agent"}
                        </span>
                      </>
                    ) : (
                      <>
                        <UserOutlined className="text-slate-400 text-[11px] shrink-0" />
                        <span className="text-slate-300 truncate">Unassigned</span>
                      </>
                    )}
                  </span>
                  <DownOutlined className="text-[8px] text-slate-500 shrink-0" />
                </button>
              </div>

              <div className="grid grid-cols-[80px_1fr] items-center gap-2 text-[11px]">
                <span className="text-slate-400">Team Inbox</span>

                {isManagerOrAdmin ? (
                  <div className="relative min-w-0">
                    <button
                      ref={teamInboxBtnRef}
                      type="button"
                      onClick={() => {
                        setIsTeamInboxMenuOpen((prev) => !prev);
                        setIsAssignMenuOpen(false);
                      }}
                      disabled={
                        !onChangeTeamInbox ||
                        isChangingInbox ||
                        teamInboxes.length === 0
                      }
                      className="flex w-full items-center justify-between gap-1.5 px-2.5 py-1.5 bg-white/[0.03] hover:bg-white/[0.07] rounded-md border border-white/[0.08] transition text-slate-200 font-medium text-[11px] disabled:opacity-50 disabled:cursor-not-allowed cursor-pointer min-w-0"
                    >
                      <span className="flex items-center gap-1.5 min-w-0">
                        <InboxOutlined className="text-slate-400 text-[11px] shrink-0" />
                        <span className="truncate">{currentInboxName}</span>
                      </span>
                      <DownOutlined className="text-[8px] text-slate-500 shrink-0" />
                    </button>

                    {isTeamInboxMenuOpen && (
                      <div
                        ref={teamInboxMenuRef}
                        className="absolute right-0 top-full mt-1 w-52 rounded-xl bg-[#181C28] border border-white/10 shadow-2xl shadow-black/80 py-1.5 z-50 animate-in fade-in zoom-in-95 duration-100 divide-y divide-white/5"
                      >
                        <div className="px-2.5 py-1 text-[10px] font-semibold text-slate-400 uppercase tracking-wider">
                          Select Team Inbox
                        </div>
                        <div className="py-1 max-h-48 overflow-y-auto no-scrollbar space-y-0.5 px-1">
                          {teamInboxes.map((inbox) => {
                            const isSelected = currentInboxId === inbox.id;
                            return (
                              <button
                                key={inbox.id}
                                type="button"
                                onClick={() => {
                                  handleSelectTeamInbox(inbox.id);
                                  setIsTeamInboxMenuOpen(false);
                                }}
                                className={`w-full flex items-center justify-between px-2 py-1.5 rounded-lg text-left text-[11px] transition cursor-pointer ${
                                  isSelected
                                    ? "bg-blue-500/20 text-blue-300 font-semibold"
                                    : "text-slate-300 hover:bg-white/5 hover:text-white"
                                }`}
                              >
                                <div className="flex items-center gap-2 truncate">
                                  <InboxOutlined className="text-slate-400 text-[11px] shrink-0" />
                                  <span className="truncate">{inbox.name}</span>
                                </div>
                                {isSelected && (
                                  <CheckOutlined className="text-blue-400 text-xs shrink-0" />
                                )}
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    )}
                  </div>
                ) : (
                  <div className="flex w-full items-center gap-1.5 text-slate-200 font-medium px-2.5 py-1.5 bg-white/[0.02] rounded-md border border-white/[0.05] min-w-0">
                    <InboxOutlined className="text-slate-400 text-[11px] shrink-0" />
                    <span className="truncate">{currentInboxName}</span>
                  </div>
                )}
              </div>

              {isAssignMenuOpen && (
                <AssigneePopover
                  menuRef={menuRef}
                  searchQuery={searchQuery}
                  onSearchChange={setSearchQuery}
                  currentUserId={currentAgentId}
                  currentUserName={currentUserName}
                  currentUserAvatar={currentUserAvatar}
                  currentAssignedId={currentAssignedId}
                  currentInboxName={currentInboxName}
                  currentInboxTeammates={currentInboxTeammates}
                  otherWorkspaceTeammates={otherWorkspaceTeammates}
                  isManagerOrAdmin={isManagerOrAdmin}
                  canReassignAcrossWorkspace={canReassignAcrossWorkspace}
                  isSearchingTeammates={isSearchingTeammates}
                  debouncedSearchQuery={debouncedSearchQuery}
                  onSelectAgent={handleSelectAgent}
                />
              )}
            </div>

            {/* 2. Customer (Contact + Company) */}
            <div className="px-3.5 py-3 space-y-2">
              <button
                onClick={() => toggleSection("userData")}
                className="w-full flex items-center justify-between text-slate-200 font-medium hover:text-white transition group cursor-pointer"
              >
                <div className="flex items-center gap-2">
                  <IdcardOutlined className="text-slate-400 text-xs" />
                  <span>Customer</span>
                </div>
                <DownOutlined
                  className={`text-[9px] text-slate-500 transition-transform duration-200 group-hover:text-slate-300 ${openSections.userData ? "rotate-0" : "-rotate-90"}`}
                />
              </button>

              {openSections.userData && (
                <div className="space-y-2 pt-0.5 text-[11px]">
                  <div className="flex items-center justify-between gap-2">
                    <span
                      className="text-slate-100 font-semibold truncate"
                      title={localContactInfo.name || "Customer"}
                    >
                      {localContactInfo.name || "Customer"}
                    </span>
                    {selectedConversation?.contactId && (
                      <div className="flex items-center gap-2 shrink-0">
                        <button
                          type="button"
                          onClick={() => setIsEditContactModalOpen(true)}
                          className="inline-flex items-center gap-1 text-[11px] text-slate-400 hover:text-slate-100 transition cursor-pointer"
                          title="Edit contact"
                        >
                          <EditOutlined className="text-[10px]" />
                          <span>Edit</span>
                        </button>
                        {canViewContacts && (
                          <Link
                            href={`/dashboard/contacts?contactId=${encodeURIComponent(selectedConversation.contactId)}&conversationId=${selectedConversation.id}&from=inbox${
                              localContactInfo.email || localContactInfo.name
                                ? `&q=${encodeURIComponent(
                                    localContactInfo.email ||
                                      localContactInfo.name ||
                                      "",
                                  )}`
                                : ""
                            }`}
                            className="inline-flex items-center gap-1 text-[11px] text-blue-400 hover:text-blue-300 transition"
                          >
                            <span>CRM</span>
                            <LinkOutlined className="text-[9px]" />
                          </Link>
                        )}
                      </div>
                    )}
                  </div>

                  {localContactInfo.email && (
                    <div className="grid grid-cols-[68px_1fr] items-center gap-2">
                      <span className="text-slate-400 flex items-center gap-1">
                        <MailOutlined className="text-[10px] text-slate-500" />
                        <span>Email</span>
                      </span>
                      <div className="flex items-center justify-end gap-1 min-w-0">
                        <span
                          className="text-slate-300 truncate"
                          title={localContactInfo.email}
                        >
                          {localContactInfo.email}
                        </span>
                        <button
                          type="button"
                          onClick={() =>
                            handleCopy(localContactInfo.email!, "email")
                          }
                          className="text-slate-500 hover:text-white transition p-0.5 rounded hover:bg-white/10 cursor-pointer shrink-0"
                          title="Copy email"
                        >
                          {copiedField === "email" ? (
                            <CheckOutlined className="text-emerald-400 text-[10px]" />
                          ) : (
                            <CopyOutlined className="text-[10px]" />
                          )}
                        </button>
                      </div>
                    </div>
                  )}

                  {localContactInfo.phone && (
                    <div className="grid grid-cols-[68px_1fr] items-center gap-2">
                      <span className="text-slate-400 flex items-center gap-1">
                        <PhoneOutlined className="text-[10px] text-slate-500" />
                        <span>Phone</span>
                      </span>
                      <div className="flex items-center justify-end gap-1 min-w-0">
                        <span className="text-slate-300 truncate">
                          {localContactInfo.phone}
                        </span>
                        <button
                          type="button"
                          onClick={() =>
                            handleCopy(localContactInfo.phone!, "phone")
                          }
                          className="text-slate-500 hover:text-white transition p-0.5 rounded hover:bg-white/10 cursor-pointer shrink-0"
                          title="Copy phone"
                        >
                          {copiedField === "phone" ? (
                            <CheckOutlined className="text-emerald-400 text-[10px]" />
                          ) : (
                            <CopyOutlined className="text-[10px]" />
                          )}
                        </button>
                      </div>
                    </div>
                  )}

                  <div className="grid grid-cols-[68px_1fr] items-center gap-2">
                    <span className="text-slate-400">Company</span>
                    <div className="min-w-0">
                      <InboxCompanyPicker
                        contactId={selectedConversation?.contactId}
                        initialCompanyName={
                          selectedConversation?.contactCompany
                        }
                      />
                    </div>
                  </div>
                </div>
              )}
            </div>

            {/* 3. Ticket */}
            {selectedConversation?.id && (
              <div className="px-3.5 py-3 space-y-2">
                <button
                  onClick={() => toggleSection("ticket")}
                  className="w-full flex items-center justify-between text-slate-200 font-medium hover:text-white transition group cursor-pointer"
                >
                  <div className="flex items-center gap-2">
                    <TagOutlined className="text-slate-400 text-xs" />
                    <span>Ticket</span>
                  </div>
                  <DownOutlined
                    className={`text-[9px] text-slate-500 transition-transform duration-200 group-hover:text-slate-300 ${openSections.ticket ? "rotate-0" : "-rotate-90"}`}
                  />
                </button>

                {openSections.ticket && (
                  <div className="pt-0.5">
                    <InboxConversationTicket
                      key={selectedConversation.id}
                      conversationId={selectedConversation.id}
                      suggestedTitle={
                        selectedConversation.emailSubject ||
                        selectedConversation.lastMessageContent
                      }
                    />
                  </div>
                )}
              </div>
            )}

            {/* 4. SLA */}
            {selectedConversation?.id && (
              <div className="px-3.5 py-3 space-y-2">
                <button
                  onClick={() => toggleSection("sla")}
                  className="w-full flex items-center justify-between text-slate-200 font-medium hover:text-white transition group cursor-pointer"
                >
                  <div className="flex items-center gap-2">
                    <ClockCircleOutlined className="text-slate-400 text-xs" />
                    <span>SLA</span>
                  </div>
                  <DownOutlined
                    className={`text-[9px] text-slate-500 transition-transform duration-200 group-hover:text-slate-300 ${openSections.sla ? "rotate-0" : "-rotate-90"}`}
                  />
                </button>

                {openSections.sla && (
                  <div className="pt-0.5">
                    <InboxConversationSla
                      key={selectedConversation.id}
                      conversationId={selectedConversation.id}
                    />
                  </div>
                )}
              </div>
            )}

            {/* 5. Conversation (Topics, Subject, Brand, ID) */}
            <div className="px-3.5 py-3 space-y-2">
              <button
                onClick={() => toggleSection("attributes")}
                className="w-full flex items-center justify-between text-slate-200 font-medium hover:text-white transition group cursor-pointer"
              >
                <div className="flex items-center gap-2">
                  <SlidersOutlined className="text-slate-400 text-xs" />
                  <span>Conversation</span>
                </div>
                <DownOutlined
                  className={`text-[9px] text-slate-500 transition-transform duration-200 group-hover:text-slate-300 ${openSections.attributes ? "rotate-0" : "-rotate-90"}`}
                />
              </button>

              {openSections.attributes && (
                <div className="space-y-2.5 pt-0.5 text-[11px]">
                  {selectedConversation?.id && (
                    <div className="space-y-1.5">
                      <div className="flex items-center justify-between">
                        <span className="text-slate-400">Topics</span>
                        <Link
                          href="/dashboard/settings?tab=tags"
                          className="text-[10px] font-medium text-blue-400 hover:text-blue-300 transition"
                        >
                          Manage
                        </Link>
                      </div>
                      <InboxConversationTopics
                        key={selectedConversation.id}
                        conversationId={selectedConversation.id}
                      />
                    </div>
                  )}

                  {selectedConversation?.emailSubject && (
                    <div className="grid grid-cols-[68px_1fr] items-start gap-2">
                      <span className="text-slate-400 mt-0.5">Subject</span>
                      <span
                        className="text-right text-slate-300 truncate"
                        title={selectedConversation.emailSubject}
                      >
                        {selectedConversation.emailSubject}
                      </span>
                    </div>
                  )}

                  {conversationBrand?.name && (
                    <div className="grid grid-cols-[68px_1fr] items-center gap-2">
                      <span className="text-slate-400">Brand</span>
                      <span
                        className="text-right truncate text-slate-300"
                        title={conversationBrand.name}
                      >
                        {conversationBrand.name}
                      </span>
                    </div>
                  )}

                  <div className="grid grid-cols-[68px_1fr] items-center gap-2">
                    <span className="text-slate-400">ID</span>
                    {selectedConversation?.id ? (
                      <div className="flex items-center justify-end gap-1 min-w-0">
                        <span
                          className="font-mono text-slate-400 text-[10px] truncate"
                          title={selectedConversation.id}
                        >
                          {selectedConversation.id.length > 16
                            ? `${selectedConversation.id.slice(0, 8)}...${selectedConversation.id.slice(-6)}`
                            : selectedConversation.id}
                        </span>
                        <button
                          type="button"
                          onClick={() =>
                            handleCopy(selectedConversation.id, "id")
                          }
                          className="text-slate-500 hover:text-white transition p-0.5 rounded hover:bg-white/10 cursor-pointer shrink-0"
                          title="Copy conversation ID"
                        >
                          {copiedField === "id" ? (
                            <CheckOutlined className="text-emerald-400 text-[10px]" />
                          ) : (
                            <CopyOutlined className="text-[10px]" />
                          )}
                        </button>
                      </div>
                    ) : (
                      <span className="text-right text-slate-500">—</span>
                    )}
                  </div>
                </div>
              )}
            </div>

            {/* 6. Recent conversations */}
            {selectedConversation?.id && selectedConversation.contactId && (
              <div className="px-3.5 py-3 space-y-2">
                <button
                  onClick={() => toggleSection("recentConversations")}
                  className="w-full flex items-center justify-between text-slate-200 font-medium hover:text-white transition group cursor-pointer"
                >
                  <div className="flex items-center gap-2">
                    <HistoryOutlined className="text-slate-400 text-xs" />
                    <span>Recent conversations</span>
                  </div>
                  <DownOutlined
                    className={`text-[9px] text-slate-500 transition-transform duration-200 group-hover:text-slate-300 ${openSections.recentConversations ? "rotate-0" : "-rotate-90"}`}
                  />
                </button>

                {openSections.recentConversations && (
                  <InboxRecentConversations
                    key={selectedConversation.id}
                    conversationId={selectedConversation.id}
                    onSelectConversation={onSelectConversation}
                  />
                )}
              </div>
            )}

            {/* 7. User notes */}
            {selectedConversation?.contactId && (
              <div className="px-3.5 py-3 space-y-2">
                <button
                  onClick={() => toggleSection("userNotes")}
                  className="w-full flex items-center justify-between text-slate-200 font-medium hover:text-white transition group cursor-pointer"
                >
                  <div className="flex items-center gap-2">
                    <FileTextOutlined className="text-slate-400 text-xs" />
                    <span>User notes</span>
                  </div>
                  <DownOutlined
                    className={`text-[9px] text-slate-500 transition-transform duration-200 group-hover:text-slate-300 ${openSections.userNotes ? "rotate-0" : "-rotate-90"}`}
                  />
                </button>

                {openSections.userNotes && (
                  <InboxUserNotes
                    key={selectedConversation.contactId}
                    contactId={selectedConversation.contactId}
                    teammates={teammates}
                  />
                )}
              </div>
            )}
          </div>
        )
      ) : !copilotEnabled ? (
        <div className="flex flex-1 flex-col items-center justify-center gap-3 px-6 py-12 text-center">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl border border-white/10 bg-white/5 text-slate-400">
            <RobotOutlined className="text-lg" />
          </div>
          <div className="space-y-1">
            <p className="text-xs font-semibold text-slate-200">
              Copilot access is turned off
            </p>
            <p className="text-[11px] leading-relaxed text-slate-400">
              Ask a workspace admin to enable Copilot access for your account in{" "}
              <span className="text-slate-300">Settings → Teammates</span>.
            </p>
          </div>
        </div>
      ) : (
        /* Copilot Tab Content */
        <InboxCopilotTab
          key={JSON.stringify([tenantId, currentUserId, selectedConversation?.id])}
          conversationId={selectedConversation?.id}
          storageKey={tenantId && currentUserId
            ? `nexushub:copilot-chat:${tenantId}:${currentUserId}:${selectedConversation?.id ?? "none"}`
            : undefined}
          onInsertDraft={selectedConversation && can(PERMISSIONS.inbox.replyConversations) &&
            (selectedConversation.channelType?.toUpperCase() !== "EMAIL" || selectedConversation.emailChannelCanSend !== false)
            ? onInsertCopilotDraft : undefined}
          onAddInternalNote={selectedConversation && currentAgentId
            ? async (text) => {
                // The new note reaches the open chat through the realtime message-created event.
                await messageService.sendInternalNote({
                  conversationId: selectedConversation.id,
                  senderId: currentAgentId,
                  senderName: user?.name || "Agent",
                  content: text,
                });
              }
            : undefined}
          onSelectMessage={onSelectCopilotMessage}
          onOpenConversation={
            onSelectConversation
              ? (id, channelType) =>
                  onSelectConversation({
                    ...(selectedConversation || ({} as NonNullable<typeof selectedConversation>)),
                    id,
                    channelType: channelType || selectedConversation?.channelType || "WEB_WIDGET",
                  })
              : undefined
          }
          assigneeName={(id) =>
            teammates.find((t) => t.id === id || t.userId === id)?.name
          }
        />
      )}

      {isEditContactModalOpen && selectedConversation?.contactId && (
        <InboxContactEditModal
          contactId={selectedConversation.contactId}
          initialName={localContactInfo.name}
          initialEmail={localContactInfo.email}
          initialPhone={localContactInfo.phone}
          open={isEditContactModalOpen}
          onClose={() => setIsEditContactModalOpen(false)}
          onSuccess={(updated) => {
            setLocalContactInfo((prev) => ({
              name: updated.name ?? prev.name,
              email: updated.email ?? prev.email,
              phone: updated.phone ?? prev.phone,
            }));
          }}
        />
      )}
    </section>
  );
}
