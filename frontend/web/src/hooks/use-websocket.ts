import { useEffect, useRef } from "react";

export interface RealtimeEventPayload<T = any> {
    type: string;
    scope: string;
    scopeId: string;
    workspaceId?: string;
    timestamp: string;
    data: T;
}

interface UseWebSocketOptions {
    userId?: string;
    selectedConvId?: string;
    onEvent?: (event: RealtimeEventPayload) => void;
}

function getWebSocketUrl(userId: string): string {
    if (process.env.NEXT_PUBLIC_WS_URL) {
        return `${process.env.NEXT_PUBLIC_WS_URL}/ws?userId=${userId}`;
    }

    const apiUrl = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1";
    const wsBase = apiUrl
        .replace(/^http:/, "ws:")
        .replace(/^https:/, "wss:")
        .replace(/\/api\/v1\/?$/, "");

    return `${wsBase}/ws?userId=${userId}`;
}

export function useWebSocket({ userId, selectedConvId, onEvent }: UseWebSocketOptions) {
    const socketRef = useRef<WebSocket | null>(null);
    const prevConvIdRef = useRef<string | undefined>(undefined);
    const onEventRef = useRef(onEvent);
    const selectedConvIdRef = useRef<string | undefined>(selectedConvId);

    useEffect(() => {
        onEventRef.current = onEvent;
    }, [onEvent]);

    useEffect(() => {
        selectedConvIdRef.current = selectedConvId;
    }, [selectedConvId]);

    useEffect(() => {
        if (!userId) return;

        const wsUrl = getWebSocketUrl(userId);
        let disposed = false;
        let retryCount = 0;
        let retryTimer: ReturnType<typeof setTimeout> | undefined;

        // Gateway giờ bắt buộc JWT lúc bắt tay. Cookie access_token có thể vừa hết hạn khi trang
        // mới tải (request API đầu tiên mới làm interceptor refresh), nên phải tự kết nối lại,
        // nếu không realtime sẽ im lặng chết cho tới khi tải lại trang.
        const connect = () => {
            const socket = new WebSocket(wsUrl);
            socketRef.current = socket;

            socket.onopen = () => {
                retryCount = 0;
                console.log("[useWebSocket] Connected to Realtime Gateway:", wsUrl);

                const initialTopics = ["conversations", `mentions:${userId}`];
                const currentConvId = selectedConvIdRef.current;
                if (currentConvId && !currentConvId.startsWith("conv-")) {
                    initialTopics.push(`conversation:${currentConvId}`);
                    prevConvIdRef.current = currentConvId;
                }

                socket.send(JSON.stringify({ action: "subscribe", topics: initialTopics }));
            };

            socket.onmessage = (event) => {
                try {
                    const payload: RealtimeEventPayload = JSON.parse(event.data);
                    console.log("[useWebSocket] Received Payload:", payload);
                    onEventRef.current?.(payload);
                } catch (err) {
                    console.error("[useWebSocket] Error parsing event:", err);
                }
            };

            socket.onerror = (event) => {
                console.error("[useWebSocket] Realtime socket error:", event);
            };

            socket.onclose = (event) => {
                console.warn("[useWebSocket] Realtime socket closed:", {
                    code: event.code,
                    reason: event.reason,
                    wasClean: event.wasClean,
                });
                if (disposed) return;
                const delay = Math.min(1000 * 2 ** retryCount, 30000);
                retryCount += 1;
                retryTimer = setTimeout(connect, delay);
            };
        };

        connect();

        return () => {
            disposed = true;
            if (retryTimer) clearTimeout(retryTimer);
            socketRef.current?.close();
            socketRef.current = null;
        };
    }, [userId]);

    useEffect(() => {
        const socket = socketRef.current;
        if (!socket) return;

        const handleSubscribe = () => {
            if (socket.readyState !== WebSocket.OPEN) return;

            if (selectedConvId && selectedConvId !== prevConvIdRef.current) {
                if (prevConvIdRef.current && !prevConvIdRef.current.startsWith("conv-")) {
                    socket.send(JSON.stringify({
                        action: "unsubscribe",
                        topics: [`conversation:${prevConvIdRef.current}`],
                    }));
                }

                if (!selectedConvId.startsWith("conv-")) {
                    socket.send(JSON.stringify({
                        action: "subscribe",
                        topics: [`conversation:${selectedConvId}`],
                    }));
                }

                prevConvIdRef.current = selectedConvId;
            }
        };

        if (socket.readyState === WebSocket.OPEN) {
            handleSubscribe();
        } else {
            socket.addEventListener("open", handleSubscribe, { once: true });
        }
    }, [selectedConvId]);

    const sendCommand = (action: string, topic: string) => {
        const socket = socketRef.current;
        if (socket && socket.readyState === WebSocket.OPEN) {
            socket.send(JSON.stringify({ action, topic }));
        }
    };

    return { sendCommand };
}
