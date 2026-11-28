"use client";

import React, { useEffect, useState, useCallback } from "react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { conversationService, TeammateWorkloadResponse } from "@/services/conversation.service";
import { StatusToast } from "../../settings/components/status-toast";
import { Avatar } from "@/components/ui/avatar";

function useDebounce<T>(value: T, delay: number): T {
    const [debouncedValue, setDebouncedValue] = useState<T>(value);
    useEffect(() => {
        const handler = setTimeout(() => {
            setDebouncedValue(value);
        }, delay);
        return () => {
            clearTimeout(handler);
        };
    }, [value, delay]);
    return debouncedValue;
}

export function AssignmentsTeammateLimitTab() {
    const tenantId = useActiveWorkspace() || "";
    const { can } = usePermissions();
    const canEditLimits = can(PERMISSIONS.settings.teams);

    const [workloads, setWorkloads] = useState<TeammateWorkloadResponse[]>([]);
    const [inboxesList, setInboxesList] = useState<Array<{ id: string; name: string }>>([]);
    const [loading, setLoading] = useState<boolean>(true);
    const [editingKey, setEditingKey] = useState<string | null>(null);
    const [tempLimit, setTempLimit] = useState<number>(0);
    const [toastMsg, setToastMsg] = useState<{ text: string; type: "success" | "error" } | null>(null);

    const [searchQuery, setSearchQuery] = useState<string>("");
    const [selectedInboxId, setSelectedInboxId] = useState<string>("all");
    const [currentPage, setCurrentPage] = useState<number>(1);
    const [pageSize, setPageSize] = useState<number>(10);
    const [totalItems, setTotalItems] = useState<number>(0);
    const [totalPages, setTotalPages] = useState<number>(1);

    const debouncedSearch = useDebounce(searchQuery, 350);


    useEffect(() => {
        if (tenantId) {
            conversationService.getInboxesByTenant(tenantId).then((res) => {
                setInboxesList(res.map(i => ({ id: i.id, name: i.name })));
        }).catch(err => console.error("Failed to load inboxes:", err));
        }
    }, [tenantId]);


    const loadTeammateWorkloads = useCallback(async () => {
        try {
            setLoading(true);
            const data = await conversationService.getTeammateWorkloadsPaged(tenantId, {
                query: debouncedSearch,
                inboxId: selectedInboxId,
                page: currentPage - 1,
                size: pageSize
            });

            setWorkloads(data.content || []);
            setTotalItems(data.totalElements);
            setTotalPages(data.totalPages);
        } catch (e) {
            console.error("Failed to load workload data:", e);
            setToastMsg({ text: "Failed to load workload data", type: "error" });
        } finally {
            setLoading(false);
        }
    }, [tenantId, debouncedSearch, selectedInboxId, currentPage, pageSize]);

    useEffect(() => {
        if (tenantId) {
            loadTeammateWorkloads();
        }
    }, [tenantId, loadTeammateWorkloads]);

    const handleStartEdit = (teammateId: string, inboxId: string, currentLimit: number) => {
        setEditingKey(`${teammateId}:${inboxId}`);
        setTempLimit(currentLimit);
    };

    const handleSaveLimit = async (inboxId: string) => {
        try {
            await conversationService.updateTeamInbox(inboxId, { maxAssignmentLimit: tempLimit });
            setToastMsg({ text: "Assignment limit updated successfully", type: "success" });
            setEditingKey(null);
            loadTeammateWorkloads();
        } catch (e) {
            setToastMsg({ text: "Failed to save assignment limit", type: "error" });
        }
    };

    const showingStart = totalItems === 0 ? 0 : (currentPage - 1) * pageSize + 1;
    const showingEnd = Math.min(currentPage * pageSize, totalItems);

    return (
        <div className="space-y-5">
            {toastMsg && (
                <StatusToast
                    message={toastMsg.text}
                    type={toastMsg.type}
                    visible={true}
                    onClose={() => setToastMsg(null)}
                />
            )}

            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div>
                <h2 className="text-sm font-bold text-white mb-1">Teammate assignment limit</h2>
                    <p className="text-xs text-slate-400 leading-relaxed">
                    Set the maximum number of conversations each teammate can handle at the same time in each inbox.
                    </p>
                </div>
            </div>

            {/* Thanh Tìm Kiếm & Bộ Lọc */}
            <div className="flex flex-col sm:flex-row gap-3 bg-[#12141a] p-4 rounded-xl border border-white/5">
                <div className="relative flex-1">
                    <span className="absolute inset-y-0 left-0 flex items-center pl-3 text-slate-500">
                        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="h-4 w-4">
                            <path strokeLinecap="round" strokeLinejoin="round" d="M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z" />
                        </svg>
                    </span>
                    <input
                        type="text"
                    placeholder="Search teammates by name or email..."
                        value={searchQuery}
                        onChange={(e) => {
                            setSearchQuery(e.target.value);
                            setCurrentPage(1);
                        }}
                        className="w-full rounded-lg border border-white/10 bg-[#0d0e12] pl-9 pr-4 py-2 text-xs text-white placeholder-slate-500 focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500"
                    />
                </div>

                <select
                    value={selectedInboxId}
                    onChange={(e) => {
                        setSelectedInboxId(e.target.value);
                        setCurrentPage(1);
                    }}
                    className="rounded-lg border border-white/10 bg-[#0d0e12] px-3 py-2 text-xs text-white focus:border-indigo-500 focus:outline-none"
                >
                        <option value="all">All inboxes</option>
                    {inboxesList.map((ib) => (
                        <option key={ib.id} value={ib.id}>
                            {ib.name}
                        </option>
                    ))}
                </select>
            </div>

            {/* Bảng Dữ Liệu */}
            <div className="rounded-xl border border-white/5 bg-[#12141a] overflow-hidden min-h-[250px] relative">
                {loading && (
                    <div className="absolute inset-0 bg-slate-950/40 backdrop-blur-[1px] flex items-center justify-center z-10">
                        <span className="text-slate-400 text-xs">Syncing data...</span>
                    </div>
                )}

                <table className="w-full text-left text-xs border-collapse">
                    <thead>
                        <tr className="border-b border-white/5 bg-slate-900/30 text-slate-400 font-semibold select-none">
                            <th className="p-4 w-1/3">Name</th>
                            <th className="p-4 w-1/3">Primary Inboxes</th>
                            <th className="p-4 w-1/3">Assignment Limit (per Inbox)</th>
                        </tr>
                    </thead>
                    <tbody className="divide-y divide-white/5">
                        {workloads.length > 0 ? (
                            workloads.map((w) => (
                                <tr key={w.teammateId} className="hover:bg-white/[0.02] transition-colors">
                                    <td className="p-4 flex items-center gap-3">
                                        <Avatar
                                            src={w.avatarUrl}
                                            name={w.name}
                                            seed={w.teammateId}
                                            size={32}
                                            className="border border-white/5"
                                        />
                                        <div className="truncate">
                                            <div className="font-semibold text-white truncate max-w-[180px]">{w.name}</div>
                                            <div className="text-[10px] text-slate-400 truncate max-w-[180px]">{w.email}</div>
                                        </div>
                                    </td>

                                    <td className="p-4">
                                        <div className="flex flex-wrap gap-1.5">
                                            {w.inboxes.length > 0 ? (
                                                w.inboxes.map((ib) => (
                                                    <span key={ib.id} className="px-2 py-0.5 rounded-full bg-indigo-500/10 text-indigo-400 border border-indigo-500/20 text-[10px] font-semibold">
                                                        {ib.name}
                                                    </span>
                                                ))
                                            ) : (
                                                <span className="text-slate-500 text-[10px] italic">Not assigned to any inbox</span>
                                            )}
                                        </div>
                                    </td>

                                    <td className="p-4">
                                        <div className="space-y-2">
                                            {w.inboxes.map((ib) => (
                                                <div key={ib.id} className="flex items-center justify-between bg-white/[0.02] border border-white/5 rounded-lg px-3 py-2 hover:bg-white/[0.04] transition-all">
                                                    <span className="text-[10px] text-slate-400 font-medium truncate max-w-[120px]">{ib.name}</span>

                                                    {canEditLimits && editingKey === `${w.teammateId}:${ib.id}` ? (
                                                        <div className="flex items-center gap-1.5">
                                                            <input
                                                                type="number"
                                                                min={0}
                                                                value={tempLimit}
                                                                onChange={(e) => setTempLimit(parseInt(e.target.value) || 0)}
                                                                className="w-14 rounded border border-indigo-500/50 bg-slate-800 px-2 py-0.5 text-xs text-white focus:outline-none"
                                                            />
                                                            <button
                                                                onClick={() => handleSaveLimit(ib.id)}
                                                                className="cursor-pointer text-[10px] text-emerald-400 hover:text-emerald-300 font-bold px-1.5"
                                                            >
                                                            Save
                                                            </button>
                                                            <button
                                                                onClick={() => setEditingKey(null)}
                                                                className="cursor-pointer text-[10px] text-slate-400 hover:text-white font-bold"
                                                            >
                                                            Cancel
                                                            </button>
                                                        </div>
                                                    ) : (
                                                        <div className="flex items-center gap-2">
                                                            <span className="font-semibold text-white">
                                                        {ib.maxAssignmentLimit === 0 ? "Unlimited" : ib.maxAssignmentLimit}
                                                            </span>
                                                            {canEditLimits && (
                                                                <button
                                                                    onClick={() => handleStartEdit(w.teammateId, ib.id, ib.maxAssignmentLimit)}
                                                                    className="cursor-pointer text-[10px] text-indigo-400 hover:text-indigo-300 hover:underline"
                                                                >
                                                                    Edit
                                                                </button>
                                                            )}
                                                        </div>
                                                    )}
                                                </div>
                                            ))}
                                        </div>
                                    </td>
                                </tr>
                            ))
                        ) : (
                            <tr>
                                <td colSpan={3} className="p-8 text-center text-slate-500 italic">
                            No teammates match the current filters.
                                </td>
                            </tr>
                        )}
                    </tbody>
                </table>
            </div>

            {/* Pagination Controls */}
            {totalPages > 1 && (
                <div className="flex items-center justify-between border-t border-white/5 pt-4 text-xs select-none">
                    <span className="text-slate-400">
                    Showing <span className="text-white font-medium">{showingStart}-{showingEnd}</span> of <span className="text-white font-medium">{totalItems}</span> teammates
                    </span>

                    <div className="flex items-center gap-3">
                        <div className="flex items-center gap-1.5 text-slate-400">
                    <span>Per page:</span>
                            <select
                                value={pageSize}
                                onChange={(e) => {
                                    setPageSize(parseInt(e.target.value));
                                    setCurrentPage(1);
                                }}
                                className="rounded border border-white/10 bg-[#0d0e12] px-2 py-1 text-xs text-white focus:outline-none"
                            >
                                <option value={10}>10</option>
                                <option value={20}>20</option>
                                <option value={50}>50</option>
                            </select>
                        </div>

                        <div className="flex items-center gap-1">
                            <button
                                onClick={() => setCurrentPage(prev => Math.max(prev - 1, 1))}
                                disabled={currentPage === 1}
                                className="flex items-center justify-center h-7 w-7 rounded-md border border-white/10 bg-[#12141a] hover:bg-slate-800 disabled:opacity-40 disabled:hover:bg-[#12141a] transition"
                            >
                                &lt;
                            </button>
                            <span className="text-slate-400">
                                Page <span className="text-white font-medium">{currentPage}</span> / {totalPages}
                            </span>
                            <button
                                onClick={() => setCurrentPage(prev => Math.min(prev + 1, totalPages))}
                                disabled={currentPage === totalPages}
                                className="flex items-center justify-center h-7 w-7 rounded-md border border-white/10 bg-[#12141a] hover:bg-slate-800 disabled:opacity-40 disabled:hover:bg-[#12141a] transition"
                            >
                                &gt;
                            </button>
                        </div>
                    </div>
                </div>
            )}
        </div>
    );
}
