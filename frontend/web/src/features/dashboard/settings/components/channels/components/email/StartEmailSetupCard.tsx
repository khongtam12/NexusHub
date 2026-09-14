"use client";

import { Plus, Mail, Trash2, Loader2 } from "lucide-react";
import { EmailChannelResponse } from "@/services/channel.service";

interface StartEmailSetupCardProps {
  channels: EmailChannelResponse[];
  isLoading: boolean;
  onOpenModal: () => void;
  onToggleStatus: (channel: EmailChannelResponse) => void;
  onDeleteChannel: (channelId: string) => void;
}

export function StartEmailSetupCard({
  channels,
  isLoading,
  onOpenModal,
  onToggleStatus,
  onDeleteChannel,
}: StartEmailSetupCardProps) {
  return (
    <div className="mx-6 mb-6 rounded-xl border border-[#353843] bg-[#1D1F28] p-[34px] space-y-6">
      {/* Card Content & Action Header */}
      <div className="space-y-4">
        <h3 className="text-[16px] font-bold text-white tracking-tight">Start email setup</h3>
        
        <p className="text-[14px] text-[#C2C4CC] leading-relaxed max-w-3xl">
          Add the email address you want to use with Intercom. This is usually the email you use to communicate with your customers. After adding your email address, we'll guide you through the rest of your setup.
        </p>

        <div>
          <button
            type="button"
            onClick={onOpenModal}
            className="text-[14px] text-white underline underline-offset-4 hover:text-[#F48A5B] transition cursor-pointer"
          >
            Connect your email support channel.
          </button>
        </div>

        <div className="pt-2">
          <button
            type="button"
            onClick={onOpenModal}
            className="inline-flex items-center gap-1.5 h-[34px] px-4 bg-[#F3F3F3] hover:bg-white text-[#17181E] text-xs font-semibold rounded-full transition shadow-sm cursor-pointer"
          >
            <Plus className="w-4 h-4 text-[#17181E]" />
            <span>New email address</span>
          </button>
        </div>
      </div>

      {/* Connected Email List Section */}
      <div className="pt-4 border-t border-[#353843]">
        <h4 className="text-xs font-semibold text-[#A1A3AF] uppercase tracking-wider mb-3">
          Connected Email Addresses ({channels.length})
        </h4>

        {isLoading ? (
          <div className="flex items-center justify-center py-6">
            <Loader2 className="w-5 h-5 animate-spin text-slate-500" />
          </div>
        ) : channels.length === 0 ? (
          <div className="rounded-xl border border-dashed border-[#353843] p-4 text-center text-xs text-[#A1A3AF]">
            No email addresses added yet. Click "+ New email address" above to connect your support mailbox.
          </div>
        ) : (
          <div className="space-y-2.5">
            {channels.map((ch) => {
              return (
                <div
                  key={ch.id}
                  className="flex items-center justify-between rounded-xl border border-[#353843] bg-[#171922] px-4 py-3"
                >
                  <div className="flex items-center gap-3">
                    <div className="h-8 w-8 rounded-lg bg-[#F48A5B]/10 flex items-center justify-center text-[#F48A5B]">
                      <Mail className="w-4 h-4" />
                    </div>
                    <div>
                      <p className="text-sm font-semibold text-white">
                        {ch.displayName}
                      </p>
                      <p className="text-xs text-[#A1A3AF]">{ch.mailboxEmail}</p>
                      <p className="text-[11px] text-[#7F8494]">
                        Inbox: {ch.targetInboxName || ch.targetInboxId || "Unassigned"}
                      </p>
                    </div>
                  </div>

                  <div className="flex items-center gap-4">
                    <button
                      type="button"
                      onClick={() => onToggleStatus(ch)}
                      className={`px-2.5 py-1 text-[11px] font-medium rounded-full transition cursor-pointer ${
                        ch.isActive
                          ? "bg-emerald-500/10 text-emerald-400 border border-emerald-500/20"
                          : "bg-slate-800 text-slate-400 border border-slate-700"
                      }`}
                    >
                      {ch.isActive ? "Active" : "Paused"}
                    </button>

                    <button
                      type="button"
                      onClick={() => onDeleteChannel(ch.id)}
                      className="p-1.5 text-slate-400 hover:text-red-400 hover:bg-white/5 rounded-lg transition"
                      title="Delete channel"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
