"use client";

import React, { useEffect, useState } from "react";
import { conversationService, TeamInboxDetail } from "@/services/conversation.service";
import { useAuthStore } from "@/stores/auth-store";
import { StatusToast } from "../../settings/components/status-toast";

export function AssignmentsGeneralTab() {
    const user = useAuthStore(state => state.user)
    const tenantId = user?.lastActiveTenantId || "";

    const [inboxes, setInboxes] = useState<TeamInboxDetail[]>([]);
    const [defaultInboxId, setDefaultInboxId] = useState<string>("all");
    const [selectedInboxId, setSelectedInboxId] = useState<string>("");
    const [selfAssign, setSelfAssign] = useState<boolean>(true);
    const [presenceEnabled, setPresenceEnabled] = useState<boolean>(true);
    const [loading, setLoading] = useState<boolean>(true);
    const [toastMsg, setToastMsg] = useState<{ text: string; type: "success" | "error" } | null>(null);

    useEffect(() => {
        if (tenantId) {
            loadSettings(true);
        }
    }, [tenantId]);

    const loadSettings = async (initial = false) => {
        try {
            if (initial) setLoading(true);
            const list = await conversationService.getInboxesByTenant(tenantId);
            const typedList = list as unknown as TeamInboxDetail[];
            setInboxes(typedList);

            const defaultInbox = typedList.find((i) => i.isDefault);
            if (defaultInbox) {
                setDefaultInboxId(defaultInbox.id);
                if (initial) {
                    setSelectedInboxId(defaultInbox.id);
                    const detail = await conversationService.getTeamInboxById(defaultInbox.id);
                    setSelfAssign(detail.selfAssignOnReply);
                    setPresenceEnabled(detail.presenceEnabled ?? true);
                }
            } else if (typedList.length > 0 && initial) {
                setSelectedInboxId(typedList[0].id);
                const detail = await conversationService.getTeamInboxById(typedList[0].id);
                setSelfAssign(detail.selfAssignOnReply);
                setPresenceEnabled(detail.presenceEnabled ?? true);
            }
        } catch (error) {
            console.error("Failed to load settings:", error);
        } finally {
            if (initial) setLoading(false);
        }
    };

    const handleSelectInbox = async (id: string) => {
        if (!id) return;
        setSelectedInboxId(id);
        try {
            const detail = await conversationService.getTeamInboxById(id);
            setSelfAssign(detail.selfAssignOnReply);
            setPresenceEnabled(detail.presenceEnabled ?? true);
        } catch (error) {
            console.error("Failed to load inbox configuration:", error);
            setToastMsg({ text: "Failed to load inbox configuration", type: "error" });
        }
    };

    const handleSetDefaultInbox = async () => {
        if (!selectedInboxId) return;
        try {
            const updated = await conversationService.updateTeamInbox(selectedInboxId, { isDefault: true });
            setDefaultInboxId(selectedInboxId);
            setInboxes((prevInboxes) =>
                prevInboxes.map((ib) => ({
                    ...ib,
                    isDefault: ib.id === selectedInboxId,
                }))
            );
            setToastMsg({ text: "Default inbox updated successfully", type: "success" });
        } catch (e) {
            setToastMsg({ text: "Failed to update default inbox", type: "error" });
        }
    };

    const handleSaveSelfAssign = async (val: boolean) => {
        if (!selectedInboxId) {
            setToastMsg({ text: "Please select an inbox to configure first", type: "error" });
            return;
        }
        try {
            const updated = await conversationService.updateTeamInbox(selectedInboxId, { selfAssignOnReply: val });
            setSelfAssign(updated.selfAssignOnReply);
            setToastMsg({ text: "Auto-assignment settings saved", type: "success" });
        } catch (e) {
            setToastMsg({ text: "Failed to save auto-assignment settings", type: "error" });
        }
    };

    const handleSavePresence = async (val: boolean) => {
        if (!selectedInboxId) {
            setToastMsg({ text: "Please select an inbox to configure first", type: "error" });
            return;
        }
        try {
            const updated = await conversationService.updateTeamInbox(selectedInboxId, { presenceEnabled: val });
            setPresenceEnabled(updated.presenceEnabled ?? true);
            setToastMsg({ text: "Presence settings saved", type: "success" });
        } catch (e) {
            setToastMsg({ text: "Failed to save presence settings", type: "error" });
        }
    };

    const selectedInbox = inboxes.find((i) => i.id === selectedInboxId);

    if (loading) {
        return <div className="text-slate-400 text-xs">Loading assignments settings...</div>;
    }

    return (
        <div className="space-y-6">
            {/* Toast Alert */}
            {toastMsg && (
                <StatusToast
                    message={toastMsg.text}
                    type={toastMsg.type}
                    visible={true}
                    onClose={() => setToastMsg(null)}
                />
            )}

            {/* Banner Intro */}
            <div className="rounded-xl border border-white/5 bg-[#12141a]/60 p-6 flex items-start gap-4">
                <div className="flex-1">
                    <h2 className="text-sm font-bold text-white mb-1">Route conversations to the right teammate</h2>
                    <p className="text-xs text-slate-400 leading-relaxed">
                        Use assignment settings to route work to the right departments based on teammate availability and workload.
                    </p>
                </div>
            </div>

            {/* Section 1: Select configured inbox and Default inbox */}
            <div className="rounded-xl border border-white/5 bg-[#12141a] p-6 flex flex-col md:flex-row md:items-center justify-between gap-4">
                <div>
                        <h3 className="text-xs font-bold text-white mb-1">Inbox to configure</h3>
                    <p className="text-[11px] text-slate-400 leading-relaxed">
                            Select a specific team inbox to configure auto-assignment rules and related settings.
                    </p>
                </div>
                <div className="flex flex-col md:flex-row items-stretch md:items-center gap-3">
                    <select
                        value={selectedInboxId}
                        onChange={(e) => handleSelectInbox(e.target.value)}
                        className="w-full md:w-64 rounded-md border border-white/10 bg-[#1e202c] px-3 py-2 text-xs text-white focus:border-indigo-500 focus:outline-none"
                    >
                        {inboxes.map((i) => (
                            <option key={i.id} value={i.id}>
                                        {i.name} {i.id === defaultInboxId ? "(Default)" : ""}
                            </option>
                        ))}
                    </select>

                    {selectedInboxId !== defaultInboxId ? (
                        <button
                            type="button"
                            onClick={handleSetDefaultInbox}
                            className="rounded-md bg-indigo-600/20 hover:bg-indigo-600 text-indigo-300 hover:text-white border border-indigo-500/30 px-3 py-2 text-xs font-semibold transition"
                        >
                                    Set as default
                        </button>
                    ) : (
                        <span className="text-[11px] text-emerald-400 bg-emerald-500/10 border border-emerald-500/20 px-3 py-2 rounded-md font-semibold text-center">
                                    This is the default inbox
                        </span>
                    )}
                </div>
            </div>

            {/* Section 2: Self-assign by replying */}
            <div className="rounded-xl border border-white/5 bg-[#12141a] p-6 grid grid-cols-1 md:grid-cols-2 gap-6">
                <div>
                    <h3 className="text-xs font-bold text-white mb-1">
                        Auto-assign on reply for inbox "{selectedInbox?.name || ""}"
                    </h3>
                    <p className="text-[11px] text-slate-400 leading-relaxed">
                        Decide what happens when an agent replies to an unassigned conversation in <span className="text-indigo-400 font-semibold">{selectedInbox?.name || ""}</span>.
                    </p>
                </div>
                <div className="flex flex-col justify-center space-y-3">
                    <label className="flex items-center gap-2.5 cursor-pointer text-xs text-slate-300 hover:text-white select-none">
                        <input
                            type="radio"
                            name="selfAssign"
                            checked={selfAssign === true}
                            onChange={() => handleSaveSelfAssign(true)}
                            className="accent-indigo-500"
                        />
                                    <span>Assign the conversation to me</span>
                    </label>
                    <label className="flex items-center gap-2.5 cursor-pointer text-xs text-slate-300 hover:text-white select-none">
                        <input
                            type="radio"
                            name="selfAssign"
                            checked={selfAssign === false}
                            onChange={() => handleSaveSelfAssign(false)}
                            className="accent-indigo-500"
                        />
                                    <span>Keep it unassigned</span>
                    </label>
                </div>
            </div>

            {/* Section 3: Presence */}
            <div className="rounded-xl border border-white/5 bg-[#12141a] p-6 grid grid-cols-1 md:grid-cols-2 gap-6">
                <div>
                    <h3 className="text-xs font-bold text-white mb-1">
                        Agent presence for inbox "{selectedInbox?.name || ""}"
                    </h3>
                    <p className="text-[11px] text-slate-400 leading-relaxed">
                        Show when other teammates are viewing or typing in the same conversation in <span className="text-indigo-400 font-semibold">{selectedInbox?.name || ""}</span> to avoid duplicate work.
                    </p>
                </div>
                <div className="flex items-center md:justify-end">
                    <label className="relative inline-flex items-center cursor-pointer">
                        <input
                            type="checkbox"
                            checked={presenceEnabled}
                            onChange={(e) => handleSavePresence(e.target.checked)}
                            className="sr-only peer"
                        />
                        <div className="w-9 h-5 bg-slate-700 peer-focus:outline-none rounded-full peer peer-checked:after:translate-x-full peer-checked:after:border-white after:content-[''] after:absolute after:top-[2px] after:left-[2px] after:bg-white after:border-slate-300 after:border after:rounded-full after:h-4 after:w-4 after:transition-all peer-checked:bg-indigo-600"></div>
                            <span className="ml-3 text-xs text-slate-400">Enable presence for this inbox</span>
                    </label>
                </div>
            </div>

            {/* Premium Sections - Disabled */}
            <div className="opacity-40 select-none pointer-events-none space-y-6">
                <div className="rounded-xl border border-white/5 bg-[#12141a] p-6 flex justify-between items-center">
                    <div>
                        <div className="flex items-center gap-2">
                            <h3 className="text-xs font-bold text-white">Automatic away mode</h3>
                            <span className="text-[9px] bg-amber-500/20 text-amber-400 border border-amber-500/30 px-2 py-0.5 rounded-full font-bold">Premium</span>
                        </div>
                            <p className="text-[11px] text-slate-400 mt-1">Automatically mark agents as away when they close the browser tab.</p>
                    </div>
                    <button className="text-xs font-bold text-indigo-400 underline">Get the feature</button>
                </div>
            </div>
        </div>
    );
}
