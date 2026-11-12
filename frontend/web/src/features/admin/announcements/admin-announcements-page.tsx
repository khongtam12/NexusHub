"use client";

import { useEffect, useState, useCallback } from "react";
import {
  Card,
  Table,
  Tag,
  Button,
  Space,
  Typography,
  Switch,
  Modal,
  Form,
  Input,
  Select,
  DatePicker,
  Popconfirm,
  Alert,
  message,
} from "antd";
import {
  PlusOutlined,
  NotificationOutlined,
  EditOutlined,
  DeleteOutlined,
  InfoCircleOutlined,
  WarningOutlined,
  AlertOutlined,
  ReloadOutlined,
} from "@ant-design/icons";
import dayjs from "dayjs";
import {
  adminAnnouncementService,
  type AnnouncementItem,
  type UpsertAnnouncementRequest,
  type AnnouncementLevel,
} from "@/services/admin-announcement.service";
import { useAdminRole } from "@/hooks/use-admin-role";

const { Title, Text, Paragraph } = Typography;
const { TextArea } = Input;
const { RangePicker } = DatePicker;

export function AdminAnnouncementsPage() {
  const { isSuperAdmin } = useAdminRole();
  const [announcements, setAnnouncements] = useState<AnnouncementItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [modalOpen, setModalOpen] = useState(false);
  const [editingItem, setEditingItem] = useState<AnnouncementItem | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();

  const fetchAnnouncements = useCallback(async () => {
    setLoading(true);
    try {
      const data = await adminAnnouncementService.getAll();
      setAnnouncements(data);
    } catch (err) {
      console.error(err);
      message.error("Không thể tải danh sách thông báo hệ thống");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchAnnouncements();
  }, [fetchAnnouncements]);

  const handleOpenModal = (item?: AnnouncementItem) => {
    setEditingItem(item || null);
    if (item) {
      form.setFieldsValue({
        title: item.title,
        content: item.content,
        level: item.level,
        active: item.active,
        dateRange:
          item.startsAt && item.endsAt
            ? [dayjs(item.startsAt), dayjs(item.endsAt)]
            : item.startsAt
              ? [dayjs(item.startsAt), null]
              : undefined,
        reason: "",
      });
    } else {
      form.resetFields();
      form.setFieldsValue({
        level: "INFO",
        active: true,
      });
    }
    setModalOpen(true);
  };

  const handleToggle = async (item: AnnouncementItem) => {
    try {
      await adminAnnouncementService.toggleActive(item.id);
      message.success(
        `Đã ${item.active ? "tắt" : "bật"} hiển thị thông báo: "${item.title}"`
      );
      fetchAnnouncements();
    } catch (err) {
      console.error(err);
      message.error("Lỗi khi chuyển trạng thái thông báo");
    }
  };

  const handleDelete = async (id: string) => {
    try {
      await adminAnnouncementService.delete(id, "Admin chủ động xoá");
      message.success("Đã xoá thông báo thành công");
      fetchAnnouncements();
    } catch (err) {
      console.error(err);
      message.error("Lỗi khi xoá thông báo");
    }
  };

  const handleSubmit = async () => {
    try {
      const values = await form.validateFields();
      setSubmitting(true);

      const [startsAt, endsAt] = values.dateRange || [];

      const payload: UpsertAnnouncementRequest = {
        id: editingItem?.id,
        title: values.title,
        content: values.content,
        level: values.level,
        active: values.active ?? true,
        startsAt: startsAt ? startsAt.toISOString() : undefined,
        endsAt: endsAt ? endsAt.toISOString() : undefined,
        reason: values.reason,
      };

      await adminAnnouncementService.upsert(payload);
      message.success(
        editingItem ? "Cập nhật thông báo thành công" : "Tạo thông báo mới thành công"
      );
      setModalOpen(false);
      fetchAnnouncements();
    } catch (err) {
      console.error(err);
      message.error("Vui lòng kiểm tra lại thông tin nhập");
    } finally {
      setSubmitting(false);
    }
  };

  const levelTag = (level: AnnouncementLevel) => {
    switch (level) {
      case "CRITICAL":
        return <Tag color="error" icon={<AlertOutlined />}>Khẩn cấp / Bảo trì</Tag>;
      case "WARNING":
        return <Tag color="warning" icon={<WarningOutlined />}>Cảnh báo sự cố</Tag>;
      default:
        return <Tag color="processing" icon={<InfoCircleOutlined />}>Thông tin</Tag>;
    }
  };

  const activeAnnouncements = announcements.filter((a) => a.active);

  const columns = [
    {
      title: "Mức độ",
      dataIndex: "level",
      key: "level",
      width: 170,
      render: (level: AnnouncementLevel) => levelTag(level),
    },
    {
      title: "Tiêu đề & Nội dung",
      key: "info",
      render: (_: unknown, record: AnnouncementItem) => (
        <div className="space-y-1">
          <div className="font-semibold text-white">{record.title}</div>
          <div className="text-xs text-zinc-400 line-clamp-2">{record.content}</div>
        </div>
      ),
    },
    {
      title: "Hiển thị",
      dataIndex: "active",
      key: "active",
      width: 110,
      render: (active: boolean, record: AnnouncementItem) => (
        <Switch
          checked={active}
          onChange={() => handleToggle(record)}
          size="small"
        />
      ),
    },
    {
      title: "Thời gian",
      key: "time",
      width: 220,
      render: (_: unknown, record: AnnouncementItem) => {
        if (!record.startsAt && !record.endsAt) {
          return <Text className="!text-zinc-500 text-xs">Vô thời hạn (Luôn bật)</Text>;
        }
        return (
          <div className="text-xs text-zinc-400">
            <div>Từ: {record.startsAt ? dayjs(record.startsAt).format("DD/MM/YYYY HH:mm") : "Bất kỳ"}</div>
            <div>Đến: {record.endsAt ? dayjs(record.endsAt).format("DD/MM/YYYY HH:mm") : "Bất kỳ"}</div>
          </div>
        );
      },
    },
    {
      title: "Người tạo",
      dataIndex: "createdBy",
      key: "createdBy",
      width: 160,
      render: (by: string) => <Text className="!text-zinc-400 text-xs">{by || "system"}</Text>,
    },
    {
      title: "Thao tác",
      key: "action",
      width: 130,
      render: (_: unknown, record: AnnouncementItem) => (
        <Space size="small">
          <Button
            type="text"
            size="small"
            icon={<EditOutlined />}
            onClick={() => handleOpenModal(record)}
          />
          {isSuperAdmin && (
            <Popconfirm
              title="Xoá thông báo"
              description="Bạn có chắc chắn muốn xoá thông báo này không?"
              onConfirm={() => handleDelete(record.id)}
              okText="Xoá"
              cancelText="Huỷ"
              okButtonProps={{ danger: true }}
            >
              <Button type="text" danger size="small" icon={<DeleteOutlined />} />
            </Popconfirm>
          )}
        </Space>
      ),
    },
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <Title level={3} className="!mb-0 !text-white">
            Thông Báo Hệ Thống & Bảo Trì
          </Title>
          <Text className="!text-zinc-400">
            Quản trị banner thông báo hiển thị toàn hệ thống tới các Tenant và người dùng vận hành.
          </Text>
        </div>
        <Space>
          <Button icon={<ReloadOutlined />} onClick={fetchAnnouncements}>
            Làm mới
          </Button>
          <Button
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => handleOpenModal()}
          >
            Đăng thông báo mới
          </Button>
        </Space>
      </div>

      {/* Live Preview of Active Banners */}
      {activeAnnouncements.length > 0 && (
        <Card
          className="!bg-[#12131a] !border-zinc-800"
          title={
            <Space>
              <NotificationOutlined className="text-amber-400" />
              <span className="text-white text-sm font-semibold">
                Xem trước Banner Đang Hoạt Động Trên Toàn Hệ Thống ({activeAnnouncements.length})
              </span>
            </Space>
          }
        >
          <div className="space-y-3">
            {activeAnnouncements.map((a) => (
              <Alert
                key={a.id}
                type={a.level === "CRITICAL" ? "error" : a.level === "WARNING" ? "warning" : "info"}
                showIcon
                message={
                  <div className="flex items-center justify-between">
                    <span className="font-semibold">{a.title}</span>
                    <span className="text-xs opacity-75">
                      {a.startsAt ? dayjs(a.startsAt).format("DD/MM HH:mm") : "Bây giờ"}
                      {a.endsAt ? ` → ${dayjs(a.endsAt).format("DD/MM HH:mm")}` : ""}
                    </span>
                  </div>
                }
                description={a.content}
              />
            ))}
          </div>
        </Card>
      )}

      {/* Table */}
      <Card className="!bg-[#12131a] !border-zinc-800">
        <Table
          dataSource={announcements}
          columns={columns}
          rowKey="id"
          loading={loading}
          pagination={{ pageSize: 10 }}
          className="ant-table-dark"
        />
      </Card>

      {/* Create / Edit Modal */}
      <Modal
        title={
          <span className="text-white font-semibold">
            {editingItem ? "Chỉnh sửa Thông báo Hệ thống" : "Tạo Thông báo Hệ thống Mới"}
          </span>
        }
        open={modalOpen}
        onOk={handleSubmit}
        onCancel={() => setModalOpen(false)}
        confirmLoading={submitting}
        okText={editingItem ? "Lưu thay đổi" : "Đăng thông báo"}
        cancelText="Huỷ"
        width={600}
        destroyOnClose
      >
        <Form form={form} layout="vertical" className="mt-4">
          <Form.Item
            name="title"
            label="Tiêu đề thông báo"
            rules={[{ required: true, message: "Vui lòng nhập tiêu đề" }]}
          >
            <Input placeholder="Ví dụ: Bảo trì nâng cấp cụm AI Engine" />
          </Form.Item>

          <Form.Item
            name="level"
            label="Mức độ nghiêm trọng"
            rules={[{ required: true, message: "Vui lòng chọn mức độ" }]}
          >
            <Select
              options={[
                { value: "INFO", label: "ℹ️ Thông tin cập nhật (INFO)" },
                { value: "WARNING", label: "⚠️ Cảnh báo sự cố / Gián đoạn nhẹ (WARNING)" },
                { value: "CRITICAL", label: "🚨 Khẩn cấp / Bảo trì toàn diện (CRITICAL)" },
              ]}
            />
          </Form.Item>

          <Form.Item
            name="content"
            label="Nội dung chi tiết"
            rules={[{ required: true, message: "Vui lòng nhập nội dung" }]}
          >
            <TextArea
              rows={4}
              placeholder="Chi tiết về thời gian dự kiến, các tính năng bị ảnh hưởng hoặc giải pháp thay thế..."
            />
          </Form.Item>

          <Form.Item
            name="dateRange"
            label="Thời gian hiển thị (Tuỳ chọn: Để trống nếu muốn hiển thị liên tục)"
          >
            <RangePicker
              showTime
              format="YYYY-MM-DD HH:mm"
              className="w-full"
              placeholder={["Thời điểm bắt đầu", "Thời điểm kết thúc"]}
            />
          </Form.Item>

          <Form.Item
            name="active"
            label="Kích hoạt hiển thị ngay"
            valuePropName="checked"
          >
            <Switch />
          </Form.Item>

          <Form.Item
            name="reason"
            label="Lý do cập nhật (Ghi vết kiểm toán Audit Log)"
          >
            <Input placeholder="Ví dụ: Thông báo lịch bảo trì định kỳ tuần 45" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}

