"use client";

import { Button, Checkbox, Form, Input, Select, Tooltip } from "antd";
import { ArrowDownOutlined, ArrowUpOutlined, DeleteOutlined, PlusOutlined } from "@ant-design/icons";
import type { TicketFieldType } from "@/services/ticket.service";
import { TICKET_FIELD_TYPE_LABELS, TICKET_LIMITS } from "@/features/dashboard/tickets/utils/ticket-labels";

const TYPE_OPTIONS = (Object.keys(TICKET_FIELD_TYPE_LABELS) as TicketFieldType[]).map((value) => ({
  value,
  label: TICKET_FIELD_TYPE_LABELS[value],
}));

export function TicketFieldsEditor() {
  const form = Form.useFormInstance();

  return (
    <Form.List
      name="fields"
      rules={[
        {
          validator: async (_, fields: unknown[] | undefined) => {
            if ((fields?.length ?? 0) > TICKET_LIMITS.fields) {
              throw new Error(`Maximum ${TICKET_LIMITS.fields} fields`);
            }
          },
        },
      ]}
    >
      {(items, { add, remove, move }, { errors }) => (
        <div className="space-y-2">
          {items.length === 0 && (
            <p className="text-xs text-slate-500">
              No custom fields yet. Add fields for agents to collect details when creating a ticket (e.g. Order ID).
            </p>
          )}

          {items.map((item, index) => {
            const saved = Boolean(form.getFieldValue(["fields", item.name, "key"]));
            return (
              <div key={item.key} className="rounded-lg border border-slate-700 p-3">
                <Form.Item name={[item.name, "key"]} hidden>
                  <Input />
                </Form.Item>
                <div className="flex flex-wrap items-start gap-2">
                  <Form.Item
                    name={[item.name, "label"]}
                    className="mb-0 min-w-[180px] flex-1"
                    dependencies={items.filter((other) => other.name !== item.name).map((other) => ["fields", other.name, "label"])}
                    rules={[
                      { required: true, whitespace: true, message: "Enter field label" },
                      { max: TICKET_LIMITS.fieldLabel, message: `Maximum ${TICKET_LIMITS.fieldLabel} characters` },
                      {
                        validator: async (_, value: string | undefined) => {
                          const label = value?.trim().toLowerCase();
                          if (!label) return;
                          const labels: Array<{ label?: string }> = form.getFieldValue("fields") ?? [];
                          const duplicates = labels.filter((f) => f?.label?.trim().toLowerCase() === label).length;
                          if (duplicates > 1) throw new Error("Duplicate field label");
                        },
                      },
                    ]}
                  >
                    <Input placeholder="Field label, e.g. Order ID" aria-label={`Field label ${index + 1}`} />
                  </Form.Item>

                  <Tooltip title={saved ? "Saved field types cannot be changed; remove and add a new field instead" : undefined}>
                    <Form.Item name={[item.name, "type"]} className="mb-0 w-[130px]">
                      <Select options={TYPE_OPTIONS} disabled={saved} aria-label={`Field type ${index + 1}`} />
                    </Form.Item>
                  </Tooltip>

                  <Form.Item name={[item.name, "required"]} valuePropName="checked" className="mb-0 pt-1">
                    <Checkbox>Required</Checkbox>
                  </Form.Item>

                  <div className="ml-auto flex">
                    <Button
                      type="text"
                      icon={<ArrowUpOutlined />}
                      disabled={index === 0}
                      onClick={() => move(index, index - 1)}
                      aria-label="Move up"
                    />
                    <Button
                      type="text"
                      icon={<ArrowDownOutlined />}
                      disabled={index === items.length - 1}
                      onClick={() => move(index, index + 1)}
                      aria-label="Move down"
                    />
                    <Button type="text" danger icon={<DeleteOutlined />} onClick={() => remove(item.name)} aria-label="Remove field" />
                  </div>
                </div>

                <Form.Item noStyle shouldUpdate={(prev, next) => prev.fields?.[item.name]?.type !== next.fields?.[item.name]?.type}>
                  {() =>
                    form.getFieldValue(["fields", item.name, "type"]) === "SELECT" ? (
                      <Form.Item
                        name={[item.name, "options"]}
                        className="mb-0 mt-2"
                        rules={[
                          { required: true, type: "array", min: 1, message: "Add at least one option" },
                          { type: "array", max: TICKET_LIMITS.options, message: `Maximum ${TICKET_LIMITS.options} options` },
                          {
                            validator: async (_, options: string[] | undefined) => {
                              if (options?.some((o) => o.trim().length === 0)) {
                                throw new Error("Options cannot be blank or whitespace only");
                              }
                              if (options?.some((o) => o.trim().length > TICKET_LIMITS.optionLength)) {
                                throw new Error(`Each option max ${TICKET_LIMITS.optionLength} characters`);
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
                          placeholder="Type an option and press Enter, e.g. Damaged item, Wrong item"
                          aria-label={`Options for field ${index + 1}`}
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
            Add field
          </Button>
        </div>
      )}
    </Form.List>
  );
}
