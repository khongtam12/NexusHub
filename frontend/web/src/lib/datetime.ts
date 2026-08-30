import dayjs, { type Dayjs } from "dayjs";
import utc from "dayjs/plugin/utc";

dayjs.extend(utc);

// Bug tìm thấy 2026-08-30: backend (Spring `LocalDateTime.now()`, container
// chạy UTC) trả timestamp KHÔNG có hậu tố zone (vd "2026-08-30T03:32:15" --
// đã tự kiểm bằng curl thẳng API). Gọi `dayjs(value)` trên chuỗi đó khiến
// dayjs coi nó là giờ ĐỊA PHƯƠNG của trình duyệt -- với người xem ở UTC+7,
// hiển thị luôn LỆCH 7 GIỜ so với thời điểm thật (03:32 hiển thị ra trong
// khi giờ thật là 10:32 ICT). Mọi timestamp SERVER SINH RA (createdAt,
// updatedAt, lastSyncedAt, startedAt/finishedAt...) phải đi qua hàm này
// trước khi format, KHÔNG gọi dayjs(value) trực tiếp.
//
// KHÔNG áp dụng hàm này cho giá trị NGƯỜI DÙNG tự chọn (vd effectiveFrom/
// effectiveTo trong content-metadata-panel.tsx) -- picker gửi lên bằng
// `.toISOString()` (đã có 'Z', đúng UTC thật), field đó cần soát riêng theo
// cặp đọc/ghi, không phải chỉ đổi chiều đọc như timestamp chỉ-đọc ở đây.
export function serverTime(value: string | null | undefined): Dayjs | null {
  if (!value) return null;
  return dayjs.utc(value).local();
}

export function formatServerTime(value: string | null | undefined, template = "YYYY-MM-DD HH:mm"): string {
  const parsed = serverTime(value);
  return parsed ? parsed.format(template) : "—";
}
