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
      console.log("🔔 [BrowserNotification] Current Permission Status:", currentPerm);

      if (currentPerm === "default") {
        try {
          currentPerm = await Notification.requestPermission();
          setPermission(currentPerm);
          console.log("🔔 [BrowserNotification] Permission result after prompt:", currentPerm);
        } catch (err) {
          console.warn("Lỗi khi xin quyền thông báo trình duyệt:", err);
        }
      }

      if (currentPerm === "granted") {
        try {
          // 1. Thử dùng Service Worker showNotification nếu có
          if ("serviceWorker" in navigator && navigator.serviceWorker.controller) {
            const reg = await navigator.serviceWorker.ready;
            await reg.showNotification(title, {
              icon: "/favicon.ico",
              badge: "/favicon.ico",
              dir: "auto",
              lang: "vi",
              ...options,
            });
            console.log("🟢 [BrowserNotification] Sent via ServiceWorker showNotification");
            return;
          }

          // 2. Thử tạo Notification chuẩn
          const noti = new Notification(title, {
            icon: "/favicon.ico",
            badge: "/favicon.ico",
            dir: "auto",
            lang: "vi",
            ...options,
          });

          console.log("🟢 [BrowserNotification] Native Desktop Notification created successfully!");

          if (onClick) {
            noti.onclick = (e) => {
              e.preventDefault();
              window.focus();
              onClick();
              noti.close();
            };
          }

          // Tự động đóng thông báo sau 6 giây
          setTimeout(() => {
            noti.close();
          }, 6000);
        } catch (err) {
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
