interface NotificationBannerProps {
  permission: NotificationPermission;
  onRequestPermission: () => void;
}

export function NotificationBanner({ permission, onRequestPermission }: NotificationBannerProps) {
  if (permission === "granted") return null;

  return (
    <div className="flex items-center justify-between px-4 py-2 bg-sky-500/10 border-b border-sky-500/20 text-xs text-sky-300 shrink-0">
      <div className="flex items-center gap-2">
        <span>🔔</span>
        <span>Bật thông báo Trình duyệt ĐỂ nhận Thông báo Desktop ở góc dưới màn hình Windows khi có tin nhắn mới từ khách hàng.</span>
      </div>
      <button
        onClick={onRequestPermission}
        className="px-3 py-1 bg-indigo-600 hover:bg-indigo-500 text-white font-bold rounded-lg transition text-[11px]"
      >
        Bật thông báo ngay
      </button>
    </div>
  );
}
