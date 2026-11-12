"use client";

import { useState } from "react";
import Link from "next/link";
import { Alert, Form, Input, Modal, Radio, Select, Switch } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import type { TeamInboxItem } from "@/services/conversation.service";
import { slaService, type SlaPolicy, type SlaPolicyPayload } from "@/services/sla.service";
import { inputToMinutes, minutesToInput } from "@/features/dashboard/slas/utils/sla-duration";
import { SlaTargetField, type SlaTargetValue } from "./sla-target-field";
import { teamInboxOptions } from "../team-inbox-options";

/** Khớp với SlaPolicyService (conversation-service). */
const MAX_NAME_LENGTH = 100;

type TargetKey = "firstResponseMinutes" | "nextResponseMinutes" | "resolutionMinutes";

const TARGETS: Array<{ key: TargetKey; label: string; description: string; defaultMinutes: number }> = [
  {
    key: "firstResponseMinutes",
    label: "Phản hồi lần đầu (FRT)",
    description: "Từ khi hội thoại cần người xử lý tới khi agent trả lời tin đầu tiên.",
    defaultMinutes: 60,
  },
  {
    key: "nextResponseMinutes",
    label: "Phản hồi các lần sau (NRT)",
    description: "Từ khi khách nhắn tiếp tới khi agent trả lời.",
    defaultMinutes: 60,
  },
  {
    key: "resolutionMinutes",
    label: "Thời gian xử lý (TTR)",
    description: "Từ khi hội thoại cần người xử lý (hoặc mở lại) tới khi được đóng.",
    defaultMinutes: 24 * 60,
  },
];

interface SlaPolicyModalProps {
  open: boolean;
  /** Có giá trị khi sửa, null khi tạo mới. */
  policy: SlaPolicy | null;
  policies: SlaPolicy[];
  teamInboxes: TeamInboxItem[];
  onClose: () => void;
  onSaved: (policy: SlaPolicy) => void;
}

/** Mount lại form mỗi lần mở để state luôn lấy từ policy đang sửa. */
export function SlaPolicyModal(props: SlaPolicyModalProps) {
  if (!props.open) return null;
  return <SlaPolicyDialog key={props.policy?.id ?? "new"} {...props} />;
}

interface FormValues {
  name: string;
  scope: "default" | "inboxes";
  inboxIds: string[];
  businessHoursOnly: boolean;
  active: boolean;
}

function initialTarget(policy: SlaPolicy | null, key: TargetKey, defaultMinutes: number): SlaTargetValue {
  const minutes = policy ? policy[key] : null;
  return minutes
    ? { enabled: true, input: minutesToInput(minutes) }
    : { enabled: !policy && key !== "nextResponseMinutes", input: minutesToInput(defaultMinutes) };
}

function SlaPolicyDialog({ policy, policies, teamInboxes, onClose, onSaved }: SlaPolicyModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [submitting, setSubmitting] = useState(false);
  const [showTargetErrors, setShowTargetErrors] = useState(false);
  const [targets, setTargets] = useState<Record<TargetKey, SlaTargetValue>>(() => ({
    firstResponseMinutes: initialTarget(policy, "firstResponseMinutes", 60),
    nextResponseMinutes: initialTarget(policy, "nextResponseMinutes", 60),
    resolutionMinutes: initialTarget(policy, "resolutionMinutes", 24 * 60),
  }));
  const scope = Form.useWatch("scope", form);

  // Mỗi team inbox chỉ thuộc một policy: inbox của policy khác hiện nhưng không chọn được.
  const takenBy = new Map<string, string>();
  for (const other of policies) {
    if (other.id === policy?.id) continue;
    for (const inboxId of other.inboxIds) takenBy.set(inboxId, other.name);
  }
  const currentDefault = policies.find((p) => p.defaultPolicy && p.id !== policy?.id);

  const minutesOf = (key: TargetKey): number | null | undefined => {
    const target = targets[key];
    if (!target.enabled) return null;
    return inputToMinutes(target.input) ?? undefined; // undefined = không hợp lệ
  };
  const targetInvalid = (key: TargetKey) => showTargetErrors && minutesOf(key) === undefined;
  const noTargets = TARGETS.every(({ key }) => !targets[key].enabled);

  const handleSubmit = async (values: FormValues) => {
    const minutes = Object.fromEntries(TARGETS.map(({ key }) => [key, minutesOf(key)])) as Record<TargetKey, number | null | undefined>;
    const invalid = Object.values(minutes).some((m) => m === undefined);
    setShowTargetErrors(invalid || noTargets);
    if (invalid || noTargets) return;

    const payload: SlaPolicyPayload = {
      name: values.name.trim(),
      defaultPolicy: values.scope === "default",
      firstResponseMinutes: minutes.firstResponseMinutes ?? null,
      nextResponseMinutes: minutes.nextResponseMinutes ?? null,
      resolutionMinutes: minutes.resolutionMinutes ?? null,
      businessHoursOnly: values.businessHoursOnly,
      active: values.active,
      inboxIds: values.scope === "inboxes" ? values.inboxIds ?? [] : [],
    };

    try {
      setSubmitting(true);
      const saved = policy ? await slaService.updatePolicy(policy.id, payload) : await slaService.createPolicy(payload);
      toast.success(policy ? "Đã cập nhật SLA policy" : "Đã tạo SLA policy");
      onSaved(saved);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không lưu được SLA policy");
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      title={policy ? "Sửa SLA policy" : "Tạo SLA policy"}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText={policy ? "Lưu" : "Tạo"}
      cancelText="Huỷ"
      confirmLoading={submitting}
      width={640}
      mask={{ closable: false }}
    >
      <Form
        form={form}
        layout="vertical"
        requiredMark={false}
        className="pt-2"
        onFinish={handleSubmit}
        // Form lỗi ở trường khác thì vẫn hiện lỗi mục tiêu, để người dùng thấy hết lỗi một lần.
        onFinishFailed={() => setShowTargetErrors(true)}
        initialValues={{
          name: policy?.name ?? "",
          scope: policy ? (policy.defaultPolicy ? "default" : "inboxes") : currentDefault ? "inboxes" : "default",
          inboxIds: policy?.inboxIds ?? [],
          businessHoursOnly: policy?.businessHoursOnly ?? false,
          active: policy?.active ?? true,
        }}
      >
        <Form.Item
          name="name"
          label="Tên"
          rules={[
            { required: true, whitespace: true, message: "Nhập tên policy" },
            { max: MAX_NAME_LENGTH, message: `Tên tối đa ${MAX_NAME_LENGTH} ký tự` },
          ]}
        >
          <Input placeholder="VD: Hỗ trợ tiêu chuẩn" maxLength={MAX_NAME_LENGTH} showCount />
        </Form.Item>

        <Form.Item name="scope" label="Áp dụng cho">
          <Radio.Group
            options={[
              { value: "default", label: "Mặc định của workspace" },
              { value: "inboxes", label: "Team inbox cụ thể" },
            ]}
          />
        </Form.Item>

        {scope === "default" && (
          <Alert
            className="mb-4"
            type="info"
            showIcon
            message={
              currentDefault
                ? `Áp dụng cho team inbox không có policy riêng. Policy "${currentDefault.name}" sẽ không còn là mặc định.`
                : "Áp dụng cho team inbox không có policy riêng."
            }
          />
        )}

        {scope === "inboxes" && (
          <Form.Item
            name="inboxIds"
            label="Team inbox"
            rules={[{ required: true, type: "array", min: 1, message: "Chọn ít nhất một team inbox" }]}
            extra="Mỗi team inbox chỉ thuộc một policy."
          >
            <Select
              mode="multiple"
              placeholder="Chọn team inbox"
              optionFilterProp="label"
              options={teamInboxOptions(teamInboxes, policy?.inboxIds).map((option) => {
                const owner = takenBy.get(option.value);
                return {
                  ...option,
                  label: owner ? `${option.label} (thuộc "${owner}")` : option.label,
                  disabled: !!owner,
                };
              })}
            />
          </Form.Item>
        )}

        <Form.Item
          label="Mục tiêu"
          required
          validateStatus={showTargetErrors ? "error" : undefined}
          help={
            showTargetErrors
              ? noTargets
                ? "Bật ít nhất một mục tiêu"
                : "Thời lượng phải là số nguyên dương, tối đa 365 ngày"
              : undefined
          }
        >
          <div className="space-y-2">
            {TARGETS.map(({ key, label, description }) => (
              <SlaTargetField
                key={key}
                label={label}
                description={description}
                value={targets[key]}
                error={targetInvalid(key)}
                onChange={(next) => setTargets((prev) => ({ ...prev, [key]: next }))}
              />
            ))}
          </div>
        </Form.Item>

        <Form.Item
          name="businessHoursOnly"
          label="Chỉ tính trong giờ làm việc"
          valuePropName="checked"
          extra={
            <span>
              Dùng office hours của team inbox của hội thoại; inbox chưa bật office hours thì tính 24/7.{" "}
              <Link href="/dashboard/settings?tab=hours" className="text-sky-400">
                Cấu hình office hours
              </Link>
            </span>
          }
        >
          <Switch />
        </Form.Item>

        <Form.Item name="active" label="Bật" valuePropName="checked" extra="Policy tắt không được gắn cho hội thoại mới.">
          <Switch />
        </Form.Item>

        {policy && (
          <Alert
            type="warning"
            showIcon
            message="Thay đổi chỉ áp dụng cho hội thoại được gắn SLA từ bây giờ; hội thoại đang chạy giữ mục tiêu cũ."
          />
        )}
      </Form>
    </Modal>
  );
}
