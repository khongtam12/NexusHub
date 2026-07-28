"use client";

import { ConversationListItem } from "@/services/conversation.service";

export type CardChannel = "messenger" | "email" | "whatsapp" | "phone";

interface DefaultCardItem {
  id: CardChannel;
  convId: string;
  title: string;
  subtitle: string;
  time: string;
  color: string;
  icon: string;
}

interface ConversationListProps {
  user?: { name?: string } | null;
  selectedCard: CardChannel;
  selectedConvId: string;
  conversations: ConversationListItem[];
  isLoading: boolean;
  onSelectCard: (channel: CardChannel, convId: string) => void;
  formatTimestamp: (isoString?: string) => string;
}

function toCardChannel(channelType?: string): CardChannel {
  const normalized = (channelType || "messenger").toLowerCase();
  if (normalized === "email") return "email";
  if (normalized === "whatsapp") return "whatsapp";
  if (normalized === "phone") return "phone";
  return "messenger";
}

export function ConversationList({
  user,
  selectedCard,
  selectedConvId,
  conversations,
  isLoading,
  onSelectCard,
  formatTimestamp,
}: ConversationListProps) {

  const defaultCardsData: DefaultCardItem[] = [
    {
      id: "messenger",
      convId: "conv-messenger",
      title: "Tam Khong [Messenger]",
      subtitle: "Xin chao! Cho minh hoi cach cai dat Widget Messenger...",
      time: "15m",
      color: "bg-sky-500",
      icon: "💬",
    },
    {
      id: "email",
      convId: "conv-email",
      title: "Bao Gia Enterprise [Email]",
      subtitle: "Kinh gui bo phan ho tro, Cho toi hoi gia goi Enterprise...",
      time: "2h",
      color: "bg-indigo-500",
      icon: "✉️",
    },
    {
      id: "whatsapp",
      convId: "conv-whatsapp",
      title: "WhatsApp Customer [WhatsApp]",
      subtitle: "Hello! Can I connect my WhatsApp Business API key...",
      time: "1d",
      color: "bg-green-500",
      icon: "📞",
    },
    {
      id: "phone",
      convId: "conv-phone",
      title: "Tu van Bao Hanh [Phone Call]",
      subtitle: "Ghi am cuoc goi ho tro ve chinh sach bao hanh...",
      time: "3d",
      color: "bg-rose-500",
      icon: "☎️",
    },
  ];

  return (
    <section className="flex flex-col bg-[#11141b] overflow-y-auto no-scrollbar">
      <div className="flex items-center justify-between border-b border-white/5 px-4 py-3">
        <div className="flex items-center gap-2">
          <span className="text-sm font-semibold">{user?.name || "Agent"}</span>
          <span className="rounded-full bg-emerald-500/10 border border-emerald-500/20 px-2 py-0.5 text-[10px] font-medium text-emerald-400">
            {conversations.length > 0 ? `${conversations.length} Open` : "4 Open"}
          </span>
        </div>
        <div className="flex gap-2">
          <button className="text-slate-400 hover:text-white text-xs" title="Refresh">
            🔄
          </button>
          <button className="text-slate-400 hover:text-white text-xs">Last activity ▾</button>
        </div>
      </div>

      <div className="flex-1 divide-y divide-white/5">
        {isLoading ? (
          <div className="p-4 text-xs text-slate-500 text-center">
            <span className="animate-spin mr-1">⏳</span> Dang tải cuộc trò chuyện từ API...
          </div>
        ) : conversations.length > 0 ? (
          conversations.map((conv) => {
            const isSelected = selectedConvId === conv.id;
            const channel = toCardChannel(conv.channelType);
            const icon =
              channel === "email" ? "✉️" : channel === "whatsapp" ? "📞" : channel === "phone" ? "☎️" : "💬";
            const color =
              channel === "email"
                ? "bg-indigo-500"
                : channel === "whatsapp"
                  ? "bg-green-500"
                  : channel === "phone"
                    ? "bg-rose-500"
                    : "bg-sky-500";

            return (
              <button
                key={conv.id}
                onClick={() => onSelectCard(channel, conv.id)}
                className={[
                  "w-full text-left p-4 transition-colors flex items-start gap-3.5",
                  isSelected ? "bg-white/5 border-l-2 border-sky-500" : "hover:bg-white/2 border-l-2 border-transparent",
                ].join(" ")}
              >
                <div
                  className={[
                    "flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-lg font-bold shadow-sm",
                    color,
                  ].join(" ")}
                >
                  {icon}
                </div>
                <div className="flex-1 min-w-0">
                  <div className="flex items-center justify-between gap-1.5">
                    <span className="text-xs font-semibold text-white truncate">
                      {conv.contactName || conv.contactId || "Khach hang"}
                    </span>
                    <span className="text-[10px] text-slate-500 shrink-0">{formatTimestamp(conv.lastMessageSentAt)}</span>
                  </div>
                  <p className="mt-1 text-xs text-slate-400 truncate leading-relaxed">
                    {conv.lastMessageContent}
                  </p>
                </div>
              </button>
            );
          })
        ) : (
          defaultCardsData.map((card) => (
            <button
              key={card.id}
              onClick={() => onSelectCard(card.id, card.convId)}
              className={[
                "w-full text-left p-4 transition-colors flex items-start gap-3.5",
                selectedCard === card.id ? "bg-white/5 border-l-2 border-sky-500" : "hover:bg-white/2 border-l-2 border-transparent",
              ].join(" ")}
            >
              <div
                className={[
                  "flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-lg font-bold shadow-sm",
                  card.color,
                ].join(" ")}
              >
                {card.icon}
              </div>
              <div className="flex-1 min-w-0">
                <div className="flex items-center justify-between gap-1.5">
                  <span className="text-xs font-semibold text-white truncate">{card.title}</span>
                  <span className="text-[10px] text-slate-500 shrink-0">{card.time}</span>
                </div>
                <p className="mt-1 text-xs text-slate-400 truncate leading-relaxed">{card.subtitle}</p>
              </div>
            </button>
          ))
        )}
      </div>
    </section>
  );
}
