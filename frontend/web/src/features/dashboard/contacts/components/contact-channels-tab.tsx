"use client";

import { useEffect, useState } from "react";
import { contactService, type ContactChannelResponse } from "@/services/contact.service";
import { toast } from "@/components/ui/toast";

const CHANNEL_LABELS: Record<string, string> = {
  WEB_WIDGET: "Web Widget",
  TELEGRAM: "Telegram",
  FB_MESSENGER: "Messenger",
  INSTAGRAM: "Instagram",
  ZALO: "Zalo",
  ZALO_BOT: "Zalo Bot",
  EMAIL: "Email",
};

export function ContactChannelsTab({ contactId }: { contactId: string }) {
  const [channels, setChannels] = useState<ContactChannelResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setIsLoading(true);
    contactService
      .getContactChannels(contactId)
      .then((data) => {
        if (!cancelled) setChannels(data);
      })
      .catch((err) => {
        console.error("Failed to load contact channels", err);
        if (!cancelled) toast.error("Failed to load channels");
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [contactId]);

  if (isLoading) {
    return <div className="py-8 text-center text-sm text-slate-500">Loading...</div>;
  }

  if (channels.length === 0) {
    return <div className="py-8 text-center text-sm text-slate-500">No channels yet</div>;
  }

  return (
    <ul className="space-y-2">
      {channels.map((channel) => (
        <li
          key={channel.id}
          className="flex items-center justify-between rounded-xl border border-white/8 bg-white/5 px-3.5 py-2.5"
        >
          <span className="text-sm font-medium text-white">
            {CHANNEL_LABELS[channel.channelType] || channel.channelType}
          </span>
          <span className="truncate text-xs text-slate-400">{channel.externalUserId}</span>
        </li>
      ))}
    </ul>
  );
}
