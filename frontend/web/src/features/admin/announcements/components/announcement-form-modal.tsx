"use client";

import { useEffect } from "react";
import { DatePicker, Form, Input, Modal, Select, Switch } from "antd";
import dayjs, { type Dayjs } from "dayjs";
import type {
  AnnouncementItem,
  AnnouncementLevel,
  UpsertAnnouncementRequest,
} from "@/services/admin-announcement.service";

const { TextArea } = Input;
const { RangePicker } = DatePicker;

const LEVEL_OPTIONS: { value: AnnouncementLevel; label: string }[] = [
  { value: "INFO", label: "Thông tin — Cập nhật, tính năng mới" },
  { value: "WARNING", label: "Cảnh báo — Sự cố hoặc gián đoạn nhẹ" },
  { value: "CRITICAL", label: "Khẩn cấp — Bảo trì toàn hệ thống" },
];

const PREVIEW_STYLES: Record<
  AnnouncementLevel,
  { container: string; dot: string; badge: string; label: string }
> = {
  INFO: {
    container: "border-sky-500/30 bg-sky-500/[0.08]",
    dot: "bg-sky-400",
    badge: "text-sky-300",
    label: "Thông tin",
  },
  WARNING: {
    container: "border-amber-500/30 bg-amber-500/[0.08]",
    dot: "bg-amber-400",
    badge: "text-amber-200",
    label: "Cảnh báo",
  },
  CRITICAL: {
    container: "border-rose-500/30 bg-rose-500/[0.08]",
    dot: "bg-rose-400",
    badge: "text-rose-300",
    label: "Khẩn cấp",
  },
};

function parseUtcDayjs(value?: string): Dayjs | null {
  if (!value) return null;
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const parsed = dayjs(hasTz ? value : `${value}Z`);
  return parsed.isValid() ? parsed : null;
}

interface FormValues {
  title: string;
  content: string;
  level: AnnouncementLevel;
  active: boolean;
  dateRange?: [Dayjs | null, Dayjs | null] | null;
  reason?: string;
}

interface AnnouncementFormModalProps {
  open: boolean;
  editingItem: AnnouncementItem | null;
  submitting: boolean;
  onCancel: () => void;
  onSubmit: (payload: UpsertAnnouncementRequest) => Promise<void>;
}

export function AnnouncementFormModal({
  open,
  editingItem,
  submitting,
  onCancel,
  onSubmit,
}: AnnouncementFormModalProps) {
  const [form] = Form.useForm<FormValues>();

  const watchedTitle = Form.useWatch("title", form);
  const watchedContent = Form.useWatch("content", form);
  const watchedLevel = Form.useWatch("level", form) ?? "INFO";
  const watchedRange = Form.useWatch("dateRange", form);

  useEffect(() => {
    if (!open) return;
    if (editingItem) {
      const start = parseUtcDayjs(editingItem.startsAt);
      const end = parseUtcDayjs(editingItem.endsAt);
      form.setFieldsValue({
        title: editingItem.title,
        content: editingItem.content,
        level: editingItem.level,
        active: editingItem.active,
        dateRange: start || end ? [start, end] : undefined,
        reason: "",
      });
    } else {
      form.resetFields();
      form.setFieldsValue({
        level: "INFO",
        active: true,
        reason: "",
      });
    }
  }, [open, editingItem, form]);

  const handleOk = async () => {
    try {
      const values = await form.validateFields();
      const [startsAt, endsAt] = values.dateRange ?? [];
      await onSubmit({
        id: editingItem?.id,
        title: values.title.trim(),
        content: values.content.trim(),
        level: values.level,
        active: values.active ?? true,
        startsAt: startsAt ? startsAt.toISOString() : undefined,
        endsAt: endsAt ? endsAt.toISOString() : undefined,
        reason: values.reason?.trim() || undefined,
      });
    } catch {
      // validation error
    }
  };

  const previewStyle = PREVIEW_STYLES[watchedLevel] ?? PREVIEW_STYLES.INFO;
  const previewStart = watchedRange?.[0];
  const previewEnd = watchedRange?.[1];

  return (
    <Modal
      open={open}
      onCancel={onCancel}
      footer={null}
      destroyOnHidden
      width={600}
      title={null}
      styles={{ body: { padding: 0 } }}
    >
      <div className="p-6">
        <div className="mb-5">
          <h3 className="text-base font-semibold text-[#F5F6F8]">
            {editingItem ? "Chỉnh sửa thông báo hệ thống" : "Đăng thông báo hệ thống mới"}
          </h3>
          <p className="mt-1 text-xs text-[#9BA3B2]">
            Banner sẽ hiển thị tới các workspace đang hoạt động trong khung thời gian cấu hình.
          </p>
        </div>

        {/* Live Banner Preview */}
        <div className={`mb-5 rounded-lg border px-4 py-3 ${previewStyle.container}`}>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <span className={`h-2 w-2 rounded-full ${previewStyle.dot}`} />
              <span className={`text-[11px] font-semibold uppercase tracking-wider ${previewStyle.badge}`}>
                {previewStyle.label}
              </span>
              <span className="text-xs font-semibold text-[#F5F6F8]">
                {watchedTitle?.trim() || "Tiêu đề thông báo xem trước"}
              </span>
            </div>
            {(previewStart || previewEnd) && (
              <span className="text-[11px] text-[#9BA3B2]">
                {previewStart ? previewStart.format("DD/MM HH:mm") : "Ngay lập tức"}
                {previewEnd ? ` → ${previewEnd.format("DD/MM HH:mm")}` : ""}
              </span>
            )}
          </div>
          <p className="mt-1 text-xs text-[#D1D7E0]">
            {watchedContent?.trim() || "Nội dung chi tiết thông báo sẽ hiển thị tại đây..."}
          </p>
        </div>

        <Form form={form} layout="vertical" requiredMark={false}>
          <Form.Item
            name="title"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                Tiêu đề <span className="text-rose-400">*</span>
              </span>
            }
            rules={[{ required: true, whitespace: true, message: "Vui lòng nhập tiêu đề" }]}
          >
            <Input placeholder="Ví dụ: Bảo trì nâng cấp hệ thống AI" />
          </Form.Item>

          <Form.Item
            name="level"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                Mức độ <span className="text-rose-400">*</span>
              </span>
            }
            rules={[{ required: true, message: "Vui lòng chọn mức độ" }]}
          >
            <Select options={LEVEL_OPTIONS} />
          </Form.Item>

          <Form.Item
            name="content"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                Nội dung chi tiết <span className="text-rose-400">*</span>
              </span>
            }
            rules={[{ required: true, whitespace: true, message: "Vui lòng nhập nội dung" }]}
          >
            <TextArea
              rows={3}
              placeholder="Mô tả thời gian dự kiến, phạm vi ảnh hưởng hoặc hướng dẫn cho người dùng..."
            />
          </Form.Item>

          <Form.Item
            name="dateRange"
            label={
              <span className="text-xs font-medium text-[#D1D7E0]">
                Khung thời gian hiển thị (để trống nếu muốn hiển thị liên tục)
              </span>
            }
          >
            <RangePicker
              showTime={{ format: "HH:mm" }}
              format="DD/MM/YYYY HH:mm"
              allowEmpty={[true, true]}
              className="!w-full"
              placeholder={["Thời điểm bắt đầu", "Thời điểm kết thúc"]}
            />
          </Form.Item>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-12">
            <Form.Item
              name="active"
              label={<span className="text-xs font-medium text-[#D1D7E0]">Kích hoạt</span>}
              valuePropName="checked"
              className="!mb-0 sm:col-span-3"
            >
              <Switch />
            </Form.Item>

            <Form.Item
              name="reason"
              label={
                <span className="text-xs font-medium text-[#D1D7E0]">
                  Lý do cập nhật (ghi nhật ký quản trị)
                </span>
              }
              className="!mb-0 sm:col-span-9"
            >
              <Input placeholder="Ví dụ: Thông báo lịch bảo trì định kỳ cuối tuần" />
            </Form.Item>
          </div>

          <div className="mt-6 flex items-center justify-end gap-2.5 border-t border-white/[0.08] pt-4">
            <button
              type="button"
              onClick={onCancel}
              disabled={submitting}
              className="rounded-lg border border-white/[0.1] bg-transparent px-4 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05] disabled:opacity-50"
            >
              Huỷ
            </button>
            <button
              type="button"
              onClick={() => void handleOk()}
              disabled={submitting}
              className="rounded-lg bg-[#F5F6F8] px-4 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:opacity-50"
            >
              {submitting ? "Đang lưu..." : editingItem ? "Lưu thay đổi" : "Đăng thông báo"}
            </button>
          </div>
        </Form>
      </div>
    </Modal>
  );
}

