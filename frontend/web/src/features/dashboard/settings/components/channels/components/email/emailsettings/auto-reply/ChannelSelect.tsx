"use client";

import { useState } from "react";
import { LayoutList, ChevronDown, Check, AlertCircle, Loader2 } from "lucide-react";
import { EmailChannelResponse } from "@/services/channel.service";

interface ChannelSelectProps {
    channels: EmailChannelResponse[];
    loading: boolean;
    value: string;
    onChange: (id: string) => void;
}


export function ChannelSelect({
    channels,
    loading,
    value,
    onChange,
}: ChannelSelectProps) {
    const [open, setOpen] = useState(false);
    // Defensive guard: ensure we always work with an array
    const channelList = Array.isArray(channels) ? channels : [];
    const selected = channelList.find((i) => i.id === value);

    return (
        <div className="relative mt-2.5">
            <p className="text-[11px] text-[#7A7D8E] mb-1.5">Select channels</p>

            {/* Trigger button */}
            <button
                type="button"
                onClick={() => setOpen((o) => !o)}
                className={[
                    "w-full flex items-center gap-2.5 rounded-xl border px-3.5 py-2.5 text-left text-[13px] transition-all",
                    open
                        ? "border-[#F48A5B]/40 bg-[#1A1D28] ring-1 ring-[#F48A5B]/20"
                        : "border-[#2E3140] bg-[#1A1D28] hover:border-[#3E4255]",
                ].join(" ")}
            >
                {loading ? (
                    <Loader2 className="w-3.5 h-3.5 animate-spin text-[#F48A5B] shrink-0" />
                ) : (
                    <LayoutList className="w-3.5 h-3.5 text-[#6B9EF5] shrink-0" />
                )}
                <span
                    className={`flex-1 truncate ${selected ? "text-white" : "text-[#555870]"
                        }`}
                >
                    {loading
                        ? "Loading channels…"
                        : selected
                            ? selected.displayName
                            : "Choose an channel"}
                </span>
                <ChevronDown
                    className={`w-3.5 h-3.5 text-[#555870] shrink-0 transition-transform duration-150 ${open ? "rotate-180" : ""
                        }`}
                />
            </button>

            {/* Dropdown list */}
            {open && (
                <div className="absolute left-0 right-0 top-full z-50 mt-1.5 rounded-xl border border-[#2E3140] bg-[#141621] py-1.5 shadow-[0_20px_60px_rgba(0,0,0,0.7)] max-h-44 overflow-y-auto">
                    {channelList.length === 0 ? (
                        <div className="flex items-center gap-2 px-4 py-3 text-xs text-[#5A5D72]">
                            <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                            No channels found for this workspace.
                        </div>
                    ) : (
                        channelList.map((channel) => (
                            <button
                                key={channel.id}
                                type="button"
                                onClick={() => {
                                    onChange(channel.id);
                                    setOpen(false);
                                }}
                                className="flex w-full items-center gap-3 px-4 py-2.5 text-left text-[13px] text-[#C8CAD4] hover:bg-white/5 transition"
                            >
                                <LayoutList className="w-3 h-3 text-[#6B9EF5] shrink-0" />
                                <span className="flex-1 truncate">{channel.displayName}</span>
                                {channel.id === value && (
                                    <Check className="w-3.5 h-3.5 text-[#F48A5B] shrink-0" />
                                )}
                            </button>
                        ))
                    )}
                </div>
            )}
        </div>
    );
}
