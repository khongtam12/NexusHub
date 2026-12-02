"use client";

import { useCallback, useEffect, useState } from "react";

export function useBrowserNotification() {
  const [permission, setPermission] = useState<NotificationPermission>("default");

  useEffect(() => {
    if (typeof window !== "undefined" && "Notification" in window) {
      // Sync browser permission after hydration without changing SSR output.
      // eslint-disable-next-line react-hooks/set-state-in-effect
      setPermission(Notification.permission);
    }
  }, []);

  const requestPermission = useCallback(async () => {
    if (typeof window !== "undefined" && "Notification" in window) {
      try {
        const res = await Notification.requestPermission();
        setPermission(res);
        return res;
      } catch (err) {
        console.warn("Lỗi khi xin quyền thông báo trình duyệt:", err);
      }
    }
    return "denied" as NotificationPermission;
  }, []);

  const sendBrowserNotification = useCallback(
    async (title: string, options?: NotificationOptions, onClick?: () => void) => {
      if (typeof window === "undefined" || !("Notification" in window)) {
        console.warn("⚠️ Trình duyệt không hỗ trợ Web Notification API");
        return;
      }

      let currentPerm = Notification.permission;

      if (currentPerm === "default") {
        try {
          currentPerm = await Notification.requestPermission();
          setPermission(currentPerm);
        } catch (err) {
          console.warn("Lỗi khi xin quyền thông báo trình duyệt:", err);
        }
      }

      if (currentPerm === "granted") {
        try {
          // Dùng Notification chuẩn trước để gắn được onclick (focus tab + điều hướng đúng hội thoại)
          const noti = new Notification(title, {
            icon: "/favicon.ico",
            badge: "/favicon.ico",
            dir: "auto",
            lang: "vi",
            ...options,
          });

          noti.onclick = (e) => {
            e.preventDefault();
            window.focus();
            onClick?.();
            noti.close();
          };

          // Tự động đóng thông báo sau 6 giây
          setTimeout(() => {
            noti.close();
          }, 6000);
        } catch (err) {
          // Fallback cho môi trường bắt buộc ServiceWorkerRegistration.showNotification
          if ("serviceWorker" in navigator && navigator.serviceWorker.controller) {
            try {
              const reg = await navigator.serviceWorker.ready;
              await reg.showNotification(title, {
                icon: "/favicon.ico",
                badge: "/favicon.ico",
                dir: "auto",
                lang: "vi",
                ...options,
              });
              return;
            } catch (swErr) {
              console.error("❌ [BrowserNotification] ServiceWorker fallback failed:", swErr);
            }
          }
          console.error("❌ [BrowserNotification] Error creating native notification:", err);
        }
      } else {
        console.warn(
          "⚠️ Quyền thông báo trình duyệt hiện đang ở trạng thái:",
          currentPerm,
          ". Vui lòng nhấp vào biểu tượng ổ khóa 🔒 trên thanh địa chỉ URL để cấp quyền Cho Phép (Allow)."
        );
      }
    },
    []
  );

  return {
    permission,
    isPermissionGranted: permission === "granted",
    requestPermission,
    sendBrowserNotification,
  };
}
