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
  if (isLoading) {
    return (
      <div className="p-12 text-center text-xs text-slate-400 flex flex-col items-center justify-center gap-3">
        <Loader2 className="w-6 h-6 animate-spin text-orange-500" />
        <span>Loading email channels...</span>
      </div>
    );
  }

  if (channels.length === 0) {
    return (
      <div className="p-12 text-center border border-dashed border-slate-800 rounded-2xl space-y-3 bg-[#14151b]/40 backdrop-blur-sm">
        <div className="mx-auto w-12 h-12 rounded-2xl bg-orange-500/10 border border-orange-500/20 flex items-center justify-center text-orange-400">
          <Mail className="w-6 h-6" />
        </div>
        <p className="text-sm text-slate-200 font-medium">No email addresses connected yet</p>
        <p className="text-xs text-slate-500 max-w-md mx-auto leading-relaxed">
          Connect your support mailbox with NexusHub to manage customer emails alongside your other channels in the Inbox.
        </p>
        <button
          type="button"
          onClick={onOpenModal}
          className="mt-2 px-4 py-2 bg-orange-500 hover:bg-orange-600 text-white font-semibold text-xs rounded-xl transition inline-flex items-center gap-2 shadow-md cursor-pointer"
        >
          <Plus className="w-4 h-4" />
          <span>Connect First Email</span>
        </button>
      </div>
    );
  }

  return (
    <div className="rounded-2xl border border-slate-800/80 bg-[#14151b] p-6 space-y-4 shadow-xl">
      <div className="flex items-center justify-between gap-4">
        <div>
          <h3 className="text-sm font-semibold text-white">
            Connected Email Addresses ({channels.length})
          </h3>
          <p className="text-xs text-slate-400 mt-0.5">
            Emails sent to these addresses arrive directly in the assigned team inbox.
          </p>
        </div>
      </div>

      <div className="space-y-2.5">
        {channels.map((ch) => (
          <div
            key={ch.id}
            className="flex items-center justify-between rounded-xl border border-slate-800/80 bg-[#090a0d] px-4 py-3 hover:border-slate-700/80 transition"
          >
            <div className="flex items-center gap-3 min-w-0">
              <div className="h-9 w-9 rounded-xl bg-orange-500/10 border border-orange-500/20 flex items-center justify-center text-orange-400 shrink-0">
                <Mail className="w-4 h-4" />
              </div>
              <div className="min-w-0">
                <p className="text-sm font-semibold text-white truncate">
                  {ch.displayName}
                </p>
                <p className="text-xs text-slate-400 truncate">{ch.mailboxEmail}</p>
                <p className="text-[11px] text-slate-500 truncate">
                  Inbox: {ch.targetInboxName || ch.targetInboxId || "Unassigned"}
                </p>
              </div>
            </div>

            <div className="flex items-center gap-3 shrink-0">
              <button
                type="button"
                onClick={() => onToggleStatus(ch)}
                className={`px-3 py-1 text-xs font-medium rounded-full transition cursor-pointer flex items-center gap-1.5 ${
                  ch.isActive
                    ? "bg-emerald-500/10 text-emerald-400 border border-emerald-500/30 hover:bg-emerald-500/20"
                    : "bg-slate-800 text-slate-400 border border-slate-700 hover:bg-slate-700"
                }`}
              >
                <span
                  className={`w-1.5 h-1.5 rounded-full ${
                    ch.isActive ? "bg-emerald-400 animate-pulse" : "bg-slate-500"
                  }`}
                />
                {ch.isActive ? "Active" : "Paused"}
              </button>

              <button
                type="button"
                onClick={() => onDeleteChannel(ch.id)}
                className="p-2 bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 rounded-xl transition border border-rose-500/20 cursor-pointer"
                title="Delete channel"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
