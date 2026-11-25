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
    label: "First response time (FRT)",
    description: "Time from when a conversation first needs an agent until the first reply.",
    defaultMinutes: 60,
  },
  {
    key: "nextResponseMinutes",
    label: "Next response time (NRT)",
    description: "Time from each follow-up customer message until an agent replies.",
    defaultMinutes: 60,
  },
  {
    key: "resolutionMinutes",
    label: "Time to resolution (TTR)",
    description: "Time from when a conversation needs an agent (or reopens) until it is resolved.",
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
      toast.success(policy ? "SLA policy updated" : "SLA policy created");
      onSaved(saved);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to save SLA policy");
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      title={policy ? "Edit SLA policy" : "New SLA policy"}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText={policy ? "Save" : "Create"}
      cancelText="Cancel"
      confirmLoading={submitting}
      okButtonProps={{ className: "!bg-indigo-600 hover:!bg-indigo-500 !border-none !text-white" }}
      width={640}
      mask={{ closable: false }}
    >
      <Form
        form={form}
        layout="vertical"
        requiredMark={false}
        className="pt-2"
        onFinish={handleSubmit}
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
          label="Name"
          rules={[
            { required: true, whitespace: true, message: "Enter a policy name" },
            { max: MAX_NAME_LENGTH, message: `Maximum ${MAX_NAME_LENGTH} characters` },
          ]}
        >
          <Input placeholder="e.g. Standard support" maxLength={MAX_NAME_LENGTH} showCount />
        </Form.Item>

        <Form.Item name="scope" label="Applies to">
          <Radio.Group
            options={[
              { value: "default", label: "Workspace default" },
              { value: "inboxes", label: "Specific team inboxes" },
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
                ? `Applies to team inboxes without a dedicated policy. "${currentDefault.name}" will no longer be the default.`
                : "Applies to team inboxes without a dedicated policy."
            }
          />
        )}

        {scope === "inboxes" && (
          <Form.Item
            name="inboxIds"
            label="Team inboxes"
            rules={[{ required: true, type: "array", min: 1, message: "Select at least one team inbox" }]}
            extra="Each team inbox can belong to only one policy."
          >
            <Select
              mode="multiple"
              placeholder="Select team inboxes"
              optionFilterProp="label"
              options={teamInboxOptions(teamInboxes, policy?.inboxIds).map((option) => {
                const owner = takenBy.get(option.value);
                return {
                  ...option,
                  label: owner ? `${option.label} (assigned to "${owner}")` : option.label,
                  disabled: !!owner,
                };
              })}
            />
          </Form.Item>
        )}

        <Form.Item
          label="Targets"
          required
          validateStatus={showTargetErrors ? "error" : undefined}
          help={
            showTargetErrors
              ? noTargets
                ? "Enable at least one target"
                : "Duration must be a positive integer, up to 365 days"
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
          label="Business hours only"
          valuePropName="checked"
          extra={
            <span>
              Uses the conversation&apos;s team inbox office hours; inboxes without office hours count 24/7.{" "}
              <Link href="/dashboard/settings?tab=hours" className="text-sky-400">
                Configure office hours
              </Link>
            </span>
          }
        >
          <Switch />
        </Form.Item>

        <Form.Item name="active" label="Active" valuePropName="checked" extra="Inactive policies are not applied to new conversations.">
          <Switch />
        </Form.Item>

        {policy && (
          <Alert
            type="warning"
            showIcon
            message="Changes only apply to conversations assigned an SLA from now on; active conversations keep their existing targets."
          />
        )}
      </Form>
    </Modal>
  );
}
