"use client";

import { Button, Checkbox, Form, Input, Select, Tooltip } from "antd";
import { ArrowDownOutlined, ArrowUpOutlined, DeleteOutlined, PlusOutlined } from "@ant-design/icons";
import type { TicketFieldType } from "@/services/ticket.service";
import { TICKET_FIELD_TYPE_LABELS, TICKET_LIMITS } from "@/features/dashboard/tickets/utils/ticket-labels";

const TYPE_OPTIONS = (Object.keys(TICKET_FIELD_TYPE_LABELS) as TicketFieldType[]).map((value) => ({
  value,
  label: TICKET_FIELD_TYPE_LABELS[value],
}));

/**
 * Danh sách trường tuỳ chỉnh trong form loại ticket (Form.List "fields").
 * Trường đã lưu (có key) không đổi được kiểu, đúng như backend kiểm tra.
 */
export function TicketFieldsEditor() {
  const form = Form.useFormInstance();

  return (
    <Form.List
      name="fields"
      rules={[
        {
          validator: async (_, fields: unknown[] | undefined) => {
            if ((fields?.length ?? 0) > TICKET_LIMITS.fields) {
              throw new Error(`Tối đa ${TICKET_LIMITS.fields} trường`);
            }
          },
        },
      ]}
    >
      {(items, { add, remove, move }, { errors }) => (
        <div className="space-y-2">
          {items.length === 0 && (
            <p className="text-xs text-slate-500">
              Chưa có trường nào. Thêm trường để agent điền thông tin cần thiết khi tạo ticket, ví dụ mã đơn hàng.
            </p>
          )}

          {items.map((item, index) => {
            const saved = Boolean(form.getFieldValue(["fields", item.name, "key"]));
            return (
              <div key={item.key} className="rounded-lg border border-slate-700 p-3">
                {/* Đăng ký key để onFinish trả về: thiếu key thì backend coi là trường mới và giá trị cũ không hiện nữa. */}
                <Form.Item name={[item.name, "key"]} hidden>
                  <Input />
                </Form.Item>
                <div className="flex flex-wrap items-start gap-2">
                  <Form.Item
                    name={[item.name, "label"]}
                    className="mb-0 min-w-[180px] flex-1"
                    // Đổi tên một trường thì kiểm tra trùng lại ở các trường khác (lỗi "trùng" không bị treo).
                    dependencies={items.filter((other) => other.name !== item.name).map((other) => ["fields", other.name, "label"])}
                    rules={[
                      { required: true, whitespace: true, message: "Nhập tên trường" },
                      { max: TICKET_LIMITS.fieldLabel, message: `Tối đa ${TICKET_LIMITS.fieldLabel} ký tự` },
                      {
                        validator: async (_, value: string | undefined) => {
                          const label = value?.trim().toLowerCase();
                          if (!label) return;
                          const labels: Array<{ label?: string }> = form.getFieldValue("fields") ?? [];
                          const duplicates = labels.filter((f) => f?.label?.trim().toLowerCase() === label).length;
                          if (duplicates > 1) throw new Error("Tên trường bị trùng");
                        },
                      },
                    ]}
                  >
                    <Input placeholder="Tên trường, VD: Mã đơn hàng" aria-label={`Tên trường ${index + 1}`} />
                  </Form.Item>

                  <Tooltip title={saved ? "Không đổi được kiểu của trường đã lưu; hãy xoá và thêm trường mới" : undefined}>
                    <Form.Item name={[item.name, "type"]} className="mb-0 w-[130px]">
                      <Select options={TYPE_OPTIONS} disabled={saved} aria-label={`Kiểu trường ${index + 1}`} />
                    </Form.Item>
                  </Tooltip>

                  <Form.Item name={[item.name, "required"]} valuePropName="checked" className="mb-0 pt-1">
                    <Checkbox>Bắt buộc</Checkbox>
                  </Form.Item>

                  <div className="ml-auto flex">
                    <Button
                      type="text"
                      icon={<ArrowUpOutlined />}
                      disabled={index === 0}
                      onClick={() => move(index, index - 1)}
                      aria-label="Chuyển lên"
                    />
                    <Button
                      type="text"
                      icon={<ArrowDownOutlined />}
                      disabled={index === items.length - 1}
                      onClick={() => move(index, index + 1)}
                      aria-label="Chuyển xuống"
                    />
                    <Button type="text" danger icon={<DeleteOutlined />} onClick={() => remove(item.name)} aria-label="Xoá trường" />
                  </div>
                </div>

                <Form.Item noStyle shouldUpdate={(prev, next) => prev.fields?.[item.name]?.type !== next.fields?.[item.name]?.type}>
                  {() =>
                    form.getFieldValue(["fields", item.name, "type"]) === "SELECT" ? (
                      <Form.Item
                        name={[item.name, "options"]}
                        className="mb-0 mt-2"
                        rules={[
                          { required: true, type: "array", min: 1, message: "Thêm ít nhất một lựa chọn" },
                          { type: "array", max: TICKET_LIMITS.options, message: `Tối đa ${TICKET_LIMITS.options} lựa chọn` },
                          {
                            validator: async (_, options: string[] | undefined) => {
                              if (options?.some((o) => o.trim().length > TICKET_LIMITS.optionLength)) {
                                throw new Error(`Mỗi lựa chọn tối đa ${TICKET_LIMITS.optionLength} ký tự`);
                              }
                            },
                          },
                        ]}
                      >
                        <Select
                          mode="tags"
                          open={false}
                          suffixIcon={null}
                          tokenSeparators={[","]}
                          placeholder="Gõ lựa chọn rồi Enter, VD: Hàng lỗi, Giao sai"
                          aria-label={`Lựa chọn của trường ${index + 1}`}
                        />
                      </Form.Item>
                    ) : null
                  }
                </Form.Item>
              </div>
            );
          })}

          <Form.ErrorList errors={errors} />

          <Button
            type="dashed"
            block
            icon={<PlusOutlined />}
            disabled={items.length >= TICKET_LIMITS.fields}
            onClick={() => add({ key: "", label: "", type: "TEXT", required: false, options: [] })}
          >
            Thêm trường
          </Button>
        </div>
      )}
    </Form.List>
  );
}
