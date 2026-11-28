import React, { type ReactNode } from "react";
import { InstagramBrandIcon, TelegramBrandIcon } from "@/components/icons/channel-brand-icons";

export interface ChannelMeta {
  icon: ReactNode;
  label: string;
  badgeBg: string;
  textColor: string;
  containerStyle: string;
}

export function getChannelMeta(channelType?: string): ChannelMeta {
  const normalized = (channelType || "messenger").toLowerCase();
  if (normalized === "email") {
    return {
      icon: "📩",
      label: "Email",
      badgeBg: "bg-indigo-600",
      textColor: "text-indigo-400",
      containerStyle: "bg-indigo-500/15 text-indigo-400 border border-indigo-500/20",
    };
  }
  if (normalized === "whatsapp") {
    return {
      icon: "📞",
      label: "WhatsApp",
      badgeBg: "bg-emerald-600",
      textColor: "text-emerald-400",
      containerStyle: "bg-emerald-500/15 text-emerald-400 border border-emerald-500/20",
    };
  }
  if (normalized === "phone" || normalized === "sms") {
    return {
      icon: "☎️",
      label: "Phone/SMS",
      badgeBg: "bg-rose-600",
      textColor: "text-rose-400",
      containerStyle: "bg-rose-500/15 text-rose-400 border border-rose-500/20",
    };
  }
  if (normalized.includes("instagram")) {
    return {
      icon: React.createElement(InstagramBrandIcon),
      label: "Instagram",
      badgeBg: "bg-gradient-to-tr from-[#f9ce34] via-[#ee2a7b] to-[#6228d7]",
      textColor: "text-pink-400",
      containerStyle: "bg-pink-500/15 text-pink-400 border border-pink-500/20",
    };
  }
  if (normalized.includes("telegram")) {
    return {
      icon: React.createElement(TelegramBrandIcon),
      label: "Telegram",
      badgeBg: "bg-[#229ED9]",
      textColor: "text-sky-400",
      containerStyle: "bg-sky-500/15 text-sky-400 border border-sky-500/20",
    };
  }
  if (normalized.includes("zalo")) {
    return {
      icon: "📱",
      label: "Zalo",
      badgeBg: "bg-blue-600",
      textColor: "text-blue-400",
      containerStyle: "bg-blue-500/15 text-blue-400 border border-blue-500/20",
    };
  }
  if (normalized.includes("widget") || normalized.includes("web")) {
    return {
      icon: "🌐",
      label: "Web Widget",
      badgeBg: "bg-teal-600",
      textColor: "text-teal-400",
      containerStyle: "bg-teal-500/15 text-teal-400 border border-teal-500/20",
    };
  }
  // Default: Messenger
  return {
    icon: "💬",
    label: "Messenger",
    badgeBg: "bg-sky-600",
    textColor: "text-sky-400",
    containerStyle: "bg-sky-500/15 text-sky-400 border border-sky-500/20",
  };
}
