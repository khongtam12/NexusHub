"use client";

import { useState } from "react";
import { Alert, Form, Input, Modal, Select, Spin } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import type { TeamInboxItem } from "@/services/conversation.service";
import { macroService, type Macro, type MacroAction, type MacroVisibility } from "@/services/macro.service";
import { MacroBodyEditor } from "@/features/dashboard/macros/editor/macro-body-editor";
import { useMacroVariables } from "@/features/dashboard/macros/hooks/use-macro-variables";
import { MacroActionEditor, isIncompleteAction } from "./macro-action-editor";
import { teamInboxOptions } from "../team-inbox-options";

/** Khớp với giới hạn ở MacroService (conversation-service). */
const MAX_NAME_LENGTH = 100;
const MAX_BODY_LENGTH = 5000;

interface MacroEditorModalProps {
  open: boolean;
  visibility: MacroVisibility;
  /** Có giá trị khi sửa, null khi tạo mới. */
  macro: Macro | null;
  teamInboxes: TeamInboxItem[];
  onClose: () => void;
  onSaved: (macro: Macro) => void;
}

/** Mount lại form mỗi lần mở để state luôn lấy từ macro đang sửa. */
export function MacroEditorModal(props: MacroEditorModalProps) {
  if (!props.open) return null;
  return <MacroEditorDialog key={props.macro?.id ?? `new-${props.visibility}`} {...props} />;
}

interface FormValues {
  name: string;
  inboxIds: string[];
}

function MacroEditorDialog({ visibility, macro, teamInboxes, onClose, onSaved }: MacroEditorModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [body, setBody] = useState(macro?.body ?? "");
  const [bodyError, setBodyError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const { variables, loaded: variablesLoaded, error: variablesError } = useMacroVariables();

  const isShared = visibility === "SHARED";
  const [actions, setActions] = useState<MacroAction[]>(macro?.actions ?? []);
  const [showActionErrors, setShowActionErrors] = useState(false);

  const validateBody = (value: string, currentActions: MacroAction[] = actions): string | null => {
    if (!value.trim() && currentActions.length === 0) return "Enter a reply body or add at least one action";
    if (value.length > MAX_BODY_LENGTH) return `Maximum ${MAX_BODY_LENGTH} characters`;
    return null;
  };

  const handleSubmit = async (values: FormValues) => {
    const error = validateBody(body);
    setBodyError(error);
    const incomplete = actions.some(isIncompleteAction);
    setShowActionErrors(incomplete);
    if (error || incomplete) return;

    const payload = {
      name: values.name.trim(),
      body: body.trim() ? body : null,
      actions,
      inboxIds: isShared ? values.inboxIds ?? [] : [],
    };

    try {
      setSubmitting(true);
      const saved = macro
        ? await macroService.update(visibility, macro.id, payload)
        : await macroService.create(visibility, payload);
      toast.success(macro ? "Macro updated" : "Macro created");
      onSaved(saved);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to save macro");
      }
    } finally {
      setSubmitting(false);
    }
  };

  const title = `${macro ? "Edit" : "New"} ${isShared ? "shared" : "personal"} macro`;

  return (
    <Modal
      title={title}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText={macro ? "Save" : "Create"}
      cancelText="Cancel"
      confirmLoading={submitting}
      okButtonProps={{
        disabled: !variablesLoaded,
        className: "!bg-indigo-600 hover:!bg-indigo-500 !border-none !text-white",
      }}
      width={640}
      mask={{ closable: false }}
    >
      <Form
        form={form}
        layout="vertical"
        onFinish={handleSubmit}
        requiredMark={false}
        className="pt-2"
        initialValues={{ name: macro?.name ?? "", inboxIds: macro?.inboxIds ?? [] }}
      >
        <Form.Item
          name="name"
          label="Macro name"
          extra="Agents type / in the composer and search by this name."
          rules={[
            { required: true, whitespace: true, message: "Enter a macro name" },
            { max: MAX_NAME_LENGTH, message: `Maximum ${MAX_NAME_LENGTH} characters` },
          ]}
        >
          <Input placeholder="e.g. Refund processed" maxLength={MAX_NAME_LENGTH} showCount />
        </Form.Item>

        <Form.Item
          label="Reply content"
          required={actions.length === 0}
          validateStatus={bodyError ? "error" : undefined}
          help={bodyError ?? undefined}
        >
          {variablesError ? (
            <Alert type="error" showIcon message="Failed to load variables. Please reopen the dialog." />
          ) : !variablesLoaded ? (
            <div className="flex h-[180px] items-center justify-center rounded-lg border border-white/10">
              <Spin size="small" />
            </div>
          ) : (
            <MacroBodyEditor
              initialValue={macro?.body}
              variables={variables}
              onChange={(value) => {
                setBody(value);
                if (bodyError) setBodyError(validateBody(value));
              }}
            />
          )}
        </Form.Item>

        {isShared && (
          <Form.Item
            name="inboxIds"
            label="Available in team inboxes"
            extra="Leave empty to make this macro available in all team inboxes."
          >
            <Select
              mode="multiple"
              allowClear
              placeholder="All team inboxes"
              optionFilterProp="label"
              options={teamInboxOptions(teamInboxes, macro?.inboxIds)}
            />
          </Form.Item>
        )}

        <Form.Item
          label="Actions after sending"
          extra="Runs after the agent sends a message using this macro. If there is no reply body, actions run immediately when selected."
          validateStatus={showActionErrors ? "error" : undefined}
          help={showActionErrors ? "Select values for incomplete actions" : undefined}
        >
          <MacroActionEditor
            value={actions}
            showErrors={showActionErrors}
            onChange={(next) => {
              setActions(next);
              if (showActionErrors) setShowActionErrors(next.some(isIncompleteAction));
              if (bodyError) setBodyError(validateBody(body, next));
            }}
          />
        </Form.Item>
      </Form>
    </Modal>
  );
}
