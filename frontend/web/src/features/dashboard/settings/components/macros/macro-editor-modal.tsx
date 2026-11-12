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
    if (!value.trim() && currentActions.length === 0) return "Nhập nội dung trả lời hoặc thêm ít nhất một action";
    if (value.length > MAX_BODY_LENGTH) return `Nội dung tối đa ${MAX_BODY_LENGTH} ký tự`;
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
      toast.success(macro ? "Đã cập nhật macro" : "Đã tạo macro");
      onSaved(saved);
    } catch (err) {
      // 403 đã được api client hiện thông báo.
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không lưu được macro");
      }
    } finally {
      setSubmitting(false);
    }
  };

  const title = `${macro ? "Sửa" : "Tạo"} macro ${isShared ? "dùng chung" : "cá nhân"}`;

  return (
    <Modal
      title={title}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      okText={macro ? "Lưu" : "Tạo"}
      cancelText="Huỷ"
      confirmLoading={submitting}
      okButtonProps={{ disabled: !variablesLoaded }}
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
          label="Tên macro"
          extra="Agent gõ / trong ô soạn tin rồi tìm theo tên này."
          rules={[
            { required: true, whitespace: true, message: "Nhập tên macro" },
            { max: MAX_NAME_LENGTH, message: `Tên tối đa ${MAX_NAME_LENGTH} ký tự` },
          ]}
        >
          <Input placeholder="VD: Hoàn tiền đã xử lý" maxLength={MAX_NAME_LENGTH} showCount />
        </Form.Item>

        <Form.Item
          label="Nội dung"
          required={actions.length === 0}
          validateStatus={bodyError ? "error" : undefined}
          help={bodyError ?? undefined}
        >
          {variablesError ? (
            <Alert type="error" showIcon message="Không tải được danh sách biến, hãy thử mở lại." />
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
            label="Dùng ở team inbox"
            extra="Để trống thì macro dùng được ở mọi team inbox."
          >
            <Select
              mode="multiple"
              allowClear
              placeholder="Mọi team inbox"
              optionFilterProp="label"
              options={teamInboxOptions(teamInboxes, macro?.inboxIds)}
            />
          </Form.Item>
        )}

        <Form.Item
          label="Action sau khi gửi"
          extra="Chạy sau khi agent gửi tin có dùng macro. Macro không có nội dung thì action chạy ngay khi chọn."
          validateStatus={showActionErrors ? "error" : undefined}
          help={showActionErrors ? "Chọn giá trị cho các action còn trống" : undefined}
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
