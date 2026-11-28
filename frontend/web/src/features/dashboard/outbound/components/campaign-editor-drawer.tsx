"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Alert, App, Button, Drawer, Input, Radio, Select, Spin } from "antd";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { channelService, type ChannelResponse, type EmailChannelResponse } from "@/services/channel.service";
import { conversationService, type TeamInboxItem } from "@/services/conversation.service";
import { segmentService, type SegmentResponse } from "@/services/segment.service";
import {
  outboundService,
  type AudiencePreview,
  type Campaign,
  type CampaignChannel,
  type RecipientSkipReason,
} from "@/services/outbound.service";
import { EmailRichEditor } from "@/features/dashboard/inbox/components/chat/EmailRichEditor";
import { CAMPAIGN_VARIABLES, SKIP_REASON_LABELS } from "../outbound-labels";

const SENDABLE_MAIL_PROVIDERS = new Set(["IMAP", "SMTP"]);
const EMAIL_VARIABLE = "{{contact.email}}";

function plainText(value: string) {
  return value.replace(/<[^>]+>/g, "").replace(/&nbsp;/g, " ").replace(/\s+/g, " ").trim();
}

function snapshot(fields: {
  name: string;
  channel: CampaignChannel;
  channelId?: string;
  segmentId?: string;
  replyInboxId?: string;
  subject: string;
  body: string;
}) {
  return JSON.stringify([
    fields.name.trim(),
    fields.channel,
    fields.channelId ?? "",
    fields.segmentId ?? "",
    fields.replyInboxId ?? "",
    fields.channel === "EMAIL" ? fields.subject.trim() : "",
    plainText(fields.body),
  ]);
}

interface CampaignEditorDrawerProps {
  open: boolean;
  tenantId: string;
  campaign: Campaign | null;
  onClose: () => void;
  onSaved: (campaign: Campaign) => void;
}

export function CampaignEditorDrawer({ open, tenantId, campaign, onClose, onSaved }: CampaignEditorDrawerProps) {
  const { modal } = App.useApp();
  const [name, setName] = useState(campaign?.name ?? "");
  const [channel, setChannel] = useState<CampaignChannel>(campaign?.channel ?? "EMAIL");
  const [channelId, setChannelId] = useState<string | undefined>(campaign?.channelId);
  const [segmentId, setSegmentId] = useState<string | undefined>(campaign?.segmentId);
  const [replyInboxId, setReplyInboxId] = useState<string | undefined>(campaign?.replyInboxId ?? undefined);
  const [subject, setSubject] = useState(campaign?.subject ?? "");
  const [body, setBody] = useState(campaign?.body ?? "");
  const [autoInboxId, setAutoInboxId] = useState<string | undefined>();
  const [initialSnapshot] = useState(() =>
    snapshot({
      name: campaign?.name ?? "",
      channel: campaign?.channel ?? "EMAIL",
      channelId: campaign?.channelId,
      segmentId: campaign?.segmentId,
      replyInboxId: campaign?.replyInboxId ?? undefined,
      subject: campaign?.subject ?? "",
      body: campaign?.body ?? "",
    })
  );
  const [insert, setInsert] = useState<{ text: string; key: number }>({ text: "", key: 0 });

  const [emailChannels, setEmailChannels] = useState<EmailChannelResponse[]>([]);
  const [telegramChannels, setTelegramChannels] = useState<ChannelResponse[]>([]);
  const [segments, setSegments] = useState<SegmentResponse[]>([]);
  const [inboxes, setInboxes] = useState<TeamInboxItem[]>([]);
  const [loadingOptions, setLoadingOptions] = useState(true);
  const [preview, setPreview] = useState<AudiencePreview | null>(null);
  const [previewing, setPreviewing] = useState(false);
  const [previewError, setPreviewError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const textAreaRef = useRef<HTMLTextAreaElement | null>(null);

  useEffect(() => {
    if (!open || !tenantId) return;
    let cancelled = false;
    Promise.all([
      channelService.getEmailChannelsActiveByTenant(tenantId).catch(() => [] as EmailChannelResponse[]),
      channelService.getChannelsByType(tenantId, "TELEGRAM").catch(() => [] as ChannelResponse[]),
      segmentService.listSegments("CONTACT").catch(() => [] as SegmentResponse[]),
      conversationService.getInboxesByTenant(tenantId).catch(() => [] as TeamInboxItem[]),
    ]).then(([emails, telegrams, segmentList, inboxList]) => {
      if (cancelled) return;
      setEmailChannels(emails);
      setTelegramChannels(telegrams.filter((item) => item.isActive));
      setSegments(segmentList);
      setInboxes(inboxList);
      setLoadingOptions(false);
    });
    return () => {
      cancelled = true;
    };
  }, [open, tenantId]);

  useEffect(() => {
    if (!channelId || !segmentId) return;
    let cancelled = false;
    const timer = setTimeout(() => {
      setPreviewing(true);
      setPreviewError(null);
      outboundService
        .previewAudience({ channel, channelId, segmentId })
        .then((result) => {
          if (!cancelled) setPreview(result);
        })
        .catch((err) => {
          if (cancelled) return;
          setPreview(null);
          setPreviewError(err instanceof ApiError && err.message ? err.message : "Không xem trước được người nhận");
        })
        .finally(() => {
          if (!cancelled) setPreviewing(false);
        });
    }, 300);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [channel, channelId, segmentId]);

  const channelOptions = useMemo(() => {
    if (channel === "EMAIL") {
      return emailChannels.map((item) => {
        const sendable = !item.mailProvider || SENDABLE_MAIL_PROVIDERS.has(item.mailProvider);
        return {
          value: item.id,
          disabled: !sendable,
          label: sendable
            ? `${item.displayName || item.mailboxEmail} (${item.mailboxEmail})`
            : `${item.displayName || item.mailboxEmail} (${item.mailboxEmail}) - chưa hỗ trợ gửi qua ${item.mailProvider}`,
        };
      });
    }
    return telegramChannels.map((item) => ({ value: item.id, label: item.displayName, disabled: false }));
  }, [channel, emailChannels, telegramChannels]);

  const replyInboxUntouched = !replyInboxId || replyInboxId === autoInboxId;

  const handleChannelChange = (next: CampaignChannel) => {
    setChannel(next);
    setChannelId(undefined);
    setPreview(null);
    if (replyInboxUntouched) {
      setReplyInboxId(undefined);
      setAutoInboxId(undefined);
    }
  };

  const handleSenderChange = (value: string) => {
    setChannelId(value);
    if (channel !== "EMAIL" || !replyInboxUntouched) return;
    const target = emailChannels.find((item) => item.id === value)?.targetInboxId;
    setReplyInboxId(target);
    setAutoInboxId(target);
  };

  const isDirty =
    snapshot({ name, channel, channelId, segmentId, replyInboxId, subject, body }) !== initialSnapshot;

  const requestClose = () => {
    if (!isDirty || saving) {
      if (!saving) onClose();
      return;
    }
    modal.confirm({
      title: "Bỏ thay đổi chưa lưu?",
      content: "Nội dung đang soạn sẽ mất nếu đóng lúc này.",
      okText: "Bỏ thay đổi",
      okButtonProps: { danger: true },
      cancelText: "Tiếp tục soạn",
      onOk: onClose,
    });
  };

  const variables = CAMPAIGN_VARIABLES.filter((variable) => variable.channels.includes(channel));
  const unusableEmailVariable = channel === "TELEGRAM" && body.includes(EMAIL_VARIABLE);

  const insertVariable = (token: string) => {
    if (channel === "EMAIL") {
      setInsert((prev) => ({ text: token, key: prev.key + 1 }));
      return;
    }
    const area = textAreaRef.current;
    if (!area) {
      setBody((prev) => prev + token);
      return;
    }
    const start = area.selectionStart ?? body.length;
    const end = area.selectionEnd ?? body.length;
    setBody(body.slice(0, start) + token + body.slice(end));
  };

  const canSave =
    name.trim().length > 0 &&
    !!channelId &&
    !!segmentId &&
    body.replace(/<[^>]+>/g, "").trim().length > 0 &&
    (channel !== "EMAIL" || subject.trim().length > 0);

  const handleSave = async () => {
    if (!channelId || !segmentId) return;
    setSaving(true);
    const payload = {
      name: name.trim(),
      channel,
      channelId,
      segmentId,
      replyInboxId: replyInboxId ?? null,
      subject: channel === "EMAIL" ? subject.trim() : null,
      body,
    };
    try {
      const saved = campaign ? await outboundService.update(campaign.id, payload) : await outboundService.create(payload);
      toast.success(campaign ? "Đã lưu chiến dịch" : "Đã tạo chiến dịch nháp");
      onSaved(saved);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không lưu được chiến dịch");
      }
    } finally {
      setSaving(false);
    }
  };

  const skippedEntries = preview
    ? (Object.entries(preview.skipped) as [RecipientSkipReason, number][]).filter(([, count]) => count > 0)
    : [];

  return (
    <Drawer
      open={open}
      onClose={requestClose}
      width={720}
      title={campaign ? "Sửa chiến dịch" : "Tạo chiến dịch"}
      destroyOnHidden
      footer={
        <div className="flex justify-end gap-2">
          <Button onClick={requestClose}>Huỷ</Button>
          <Button type="primary" loading={saving} disabled={!canSave} onClick={handleSave}>
            Lưu nháp
          </Button>
        </div>
      }
    >
      {loadingOptions ? (
        <div className="flex justify-center py-10">
          <Spin />
        </div>
      ) : (
        <div className="space-y-5 text-sm">
          <Field label="Tên chiến dịch">
            <Input value={name} maxLength={150} onChange={(e) => setName(e.target.value)} placeholder="Ví dụ: Ưu đãi tháng 11" />
          </Field>

          <Field label="Kênh">
            <Radio.Group value={channel} onChange={(e) => handleChannelChange(e.target.value)} disabled={!!campaign}>
              <Radio.Button value="EMAIL">Email</Radio.Button>
              <Radio.Button value="TELEGRAM">Telegram</Radio.Button>
            </Radio.Group>
          </Field>

          <Field
            label={channel === "EMAIL" ? "Gửi từ kênh email" : "Gửi qua bot Telegram"}
            hint={channel === "EMAIL" ? "Hiện chỉ gửi được qua mailbox kết nối IMAP/SMTP." : undefined}
          >
            <Select
              className="w-full"
              value={channelId}
              onChange={handleSenderChange}
              options={channelOptions}
              placeholder={channelOptions.length ? "Chọn kênh gửi" : "Chưa có kênh nào đang bật"}
            />
          </Field>

          <Field label="Đối tượng (segment contact)">
            <Select
              className="w-full"
              showSearch
              optionFilterProp="label"
              value={segmentId}
              onChange={setSegmentId}
              options={segments.map((item) => ({ value: item.id, label: item.name }))}
              placeholder="Chọn segment"
            />
            {previewing && <div className="mt-2 text-xs text-slate-400">Đang tính số người nhận...</div>}
            {previewError && <Alert className="mt-2" type="error" showIcon message={previewError} />}
            {preview && !previewing && (
              <div className="mt-2 rounded-lg border border-white/10 bg-white/5 px-3 py-2 text-xs">
                <span className="font-semibold text-white">{preview.eligible}</span> người nhận hợp lệ trên{" "}
                {preview.total} contact.
                {skippedEntries.length > 0 && (
                  <span className="text-slate-400">
                    {" "}
                    Bị loại: {skippedEntries.map(([reason, count]) => `${SKIP_REASON_LABELS[reason]} ${count}`).join(", ")}.
                  </span>
                )}
              </div>
            )}
          </Field>

          <Field
            label="Team inbox nhận câu trả lời"
            hint="Khách trả lời sẽ vào hàng đợi của team inbox này. Để trống: dùng team inbox gắn với kênh gửi, nếu không có thì inbox mặc định."
          >
            <Select
              className="w-full"
              allowClear
              value={replyInboxId}
              onChange={(value) => {
                setReplyInboxId(value);
                setAutoInboxId(undefined);
              }}
              options={inboxes.map((inbox) => ({ value: inbox.id, label: inbox.name }))}
              placeholder="Theo kênh gửi"
            />
          </Field>

          {channel === "EMAIL" && (
            <Field label="Tiêu đề">
              <Input value={subject} maxLength={255} onChange={(e) => setSubject(e.target.value)} />
            </Field>
          )}

          <Field label="Nội dung">
            <div className="mb-2 flex flex-wrap gap-1.5">
              {variables.map((variable) => (
                <Button key={variable.token} size="small" onClick={() => insertVariable(variable.token)}>
                  + {variable.label}
                </Button>
              ))}
            </div>
            {channel === "EMAIL" ? (
              <div className="rounded-lg border border-white/10">
                <EmailRichEditor
                  initialContent={campaign?.channel === "EMAIL" ? campaign.body : ""}
                  onChange={setBody}
                  insertText={insert.text}
                  insertTextKey={insert.key}
                  placeholder="Soạn nội dung email..."
                />
              </div>
            ) : (
              <Input.TextArea
                ref={(instance) => {
                  textAreaRef.current = instance?.resizableTextArea?.textArea ?? null;
                }}
                value={body}
                onChange={(e) => setBody(e.target.value)}
                autoSize={{ minRows: 6, maxRows: 14 }}
                maxLength={4000}
                showCount
                placeholder="Soạn tin nhắn Telegram..."
              />
            )}
            {unusableEmailVariable && (
              <Alert
                className="mt-2"
                type="warning"
                showIcon
                message="Biến Email sẽ để trống với Telegram. Nên xoá {{contact.email}} khỏi nội dung."
              />
            )}
            {channel === "EMAIL" && (
              <div className="mt-2 text-xs text-slate-400">Link huỷ đăng ký sẽ tự động được thêm vào cuối email.</div>
            )}
          </Field>
        </div>
      )}
    </Drawer>
  );
}

function Field({ label, hint, children }: { label: string; hint?: string; children: React.ReactNode }) {
  return (
    <div>
      <div className="mb-1.5 font-medium text-slate-200">{label}</div>
      {children}
      {hint && <div className="mt-1 text-xs text-slate-500">{hint}</div>}
    </div>
  );
}
