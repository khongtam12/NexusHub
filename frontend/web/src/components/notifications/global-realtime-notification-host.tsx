"use client";

import { useCallback, useEffect, useRef, type ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";
import { useWebSocket } from "@/hooks/use-websocket";
import { useSoundNotification } from "@/hooks/use-sound-notification";
import { useBrowserNotification } from "@/hooks/use-browser-notification";
import {
  MessageToastProvider,
  useMessageToast,
} from "@/components/notifications/message-toast-provider";

function GlobalRealtimeNotificationListener() {
  const pathname = usePathname();
  const router = useRouter();
  const user = useAuthStore((state) => state.user);
  const currentUserId = user?.agentId || user?.id || "";
  const isInboxRoute = Boolean(pathname?.startsWith("/dashboard/inbox"));

  const { playChime } = useSoundNotification();
  const { sendBrowserNotification, requestPermission } =
    useBrowserNotification();
  const { showToast } = useMessageToast();
  const processedRef = useRef<Map<string, number>>(new Map());

  useEffect(() => {
    if (
      typeof window !== "undefined" &&
      "Notification" in window &&
      Notification.permission === "default"
    ) {
      void requestPermission();
    }
  }, [requestPermission]);

  const navigateToConversation = useCallback(
    (conversationId: string) => {
      if (!conversationId) return;
      router.push(
        `/dashboard/inbox?conversationId=${encodeURIComponent(conversationId)}`,
      );
    },
    [router],
  );

  // Chỉ mở socket nền khi user đang ở trang khác ngoài /dashboard/inbox
  // (khi đang ở /dashboard/inbox thì useInboxRealtime đã quản lý socket chính).
  useWebSocket({
    userId: isInboxRoute ? "" : currentUserId,
    onEvent: (payload) => {
      if (isInboxRoute) return;

      if (payload.type === "message.created" && payload.data) {
        const data = payload.data;
        const senderType = String(
          data.senderType || data.sender_type || "",
        ).toUpperCase();
        const isInternal = Boolean(data.isInternal || data.is_internal);
        const isAgentSender =
          senderType === "AGENT" ||
          senderType === "SYSTEM" ||
          senderType === "AI" ||
          (currentUserId !== "" &&
            String(data.senderId || data.sender_id || "") === currentUserId);
        if (isAgentSender || isInternal) {
          return;
        }

        const conversationId = String(
          payload.scopeId || data.conversationId || data.conversation_id || "",
        );
        if (!conversationId) return;

        const msgId = data.messageId || data.id;
        const dedupeKey = msgId
          ? `global-msg:${msgId}`
          : `global-msg:${conversationId}:${data.content || ""}:${payload.timestamp || ""}`;
        const now = Date.now();
        processedRef.current.forEach((seenAt, key) => {
          if (now - seenAt > 10_000) processedRef.current.delete(key);
        });
        if (processedRef.current.has(dedupeKey)) return;
        processedRef.current.set(dedupeKey, now);

        const contactName =
          data.senderName || data.sender_name || "New customer";
        const snippet =
          data.subject ||
          data.content ||
          (Array.isArray(data.attachments) && data.attachments.length > 0
            ? "Sent an attachment"
            : "New message");
        const channelType =
          data.channelType ||
          (String(data.messageType || data.message_type || "").toUpperCase() ===
          "EMAIL"
            ? "EMAIL"
            : undefined);

        playChime();
        showToast({
          conversationId,
          contactName,
          content: snippet,
          channelType,
        });
        void sendBrowserNotification(
          `New message from ${contactName}`,
          {
            body: snippet,
            tag: conversationId,
          },
          () => navigateToConversation(conversationId),
        );
        return;
      }

      if (payload.type === "mention.created" && payload.data) {
        const data = payload.data;
        const mentionedAgentId = payload.scopeId || data.mentionedAgentId;
        if (!mentionedAgentId || mentionedAgentId !== currentUserId) return;

        const conversationId = String(data.conversationId || "");
        if (!conversationId) return;

        const title = data.contactName || "You were @mentioned";
        const body =
          data.preview ||
          data.content ||
          "You were mentioned in an internal note";

        playChime();
        showToast({
          conversationId,
          contactName: title,
          content: body,
          channelType: data.channelType,
        });
        void sendBrowserNotification(
          title,
          {
            body,
            tag: `mention-${conversationId}`,
          },
          () => navigateToConversation(conversationId),
        );
      }
    },
  });

  return null;
}

export function GlobalRealtimeNotificationHost({
  children,
}: {
  children: ReactNode;
}) {
  const router = useRouter();

  const handleSelectConversation = useCallback(
    (conversationId: string) => {
      if (!conversationId) return;
      router.push(
        `/dashboard/inbox?conversationId=${encodeURIComponent(conversationId)}`,
      );
    },
    [router],
  );

  return (
    <MessageToastProvider onSelectConversation={handleSelectConversation}>
      <GlobalRealtimeNotificationListener />
      {children}
    </MessageToastProvider>
  );
}
