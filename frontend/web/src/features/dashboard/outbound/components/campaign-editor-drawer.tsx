"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Alert, App, Button, Divider, Drawer, Form, Input, Modal, Radio, Select, Spin } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { channelService, type ChannelResponse, type EmailChannelResponse } from "@/services/channel.service";
import { conversationService, type TeamInboxItem } from "@/services/conversation.service";
import { segmentService, type SegmentResponse, type SegmentRule } from "@/services/segment.service";
import { SegmentRuleBuilder } from "@/features/dashboard/contacts/components/segment-rule-builder";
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

const EMPTY_SEGMENT_RULE: SegmentRule = { operator: "AND", conditions: [] };
const UNARY_COMPARATORS = new Set(["IS_KNOWN", "IS_UNKNOWN"]);

interface CampaignEditorDrawerProps {
  open: boolean;
  tenantId: string;
  campaign: Campaign | null;
  canSendEmail: boolean;
  onClose: () => void;
  onSaved: (campaign: Campaign) => void;
}

export function CampaignEditorDrawer({ open, tenantId, campaign, canSendEmail, onClose, onSaved }: CampaignEditorDrawerProps) {
  const { modal } = App.useApp();
  const { can } = usePermissions();
  const canManageSegments = can(PERMISSIONS.data.workspace);

  const [name, setName] = useState(campaign?.name ?? "");
  const [channel, setChannel] = useState<CampaignChannel>(campaign?.channel ?? (canSendEmail ? "EMAIL" : "TELEGRAM"));
  const [channelId, setChannelId] = useState<string | undefined>(campaign?.channelId);
  const [segmentId, setSegmentId] = useState<string | undefined>(campaign?.segmentId);
  const [replyInboxId, setReplyInboxId] = useState<string | undefined>(campaign?.replyInboxId ?? undefined);
  const [subject, setSubject] = useState(campaign?.subject ?? "");
  const [body, setBody] = useState(campaign?.body ?? "");
  const [autoInboxId, setAutoInboxId] = useState<string | undefined>();
  const [initialSnapshot] = useState(() =>
    snapshot({
      name: campaign?.name ?? "",
      channel: campaign?.channel ?? (canSendEmail ? "EMAIL" : "TELEGRAM"),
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
  const [segmentDropdownOpen, setSegmentDropdownOpen] = useState(false);
  const [createSegmentOpen, setCreateSegmentOpen] = useState(false);
  const [segmentName, setSegmentName] = useState("");
  const [segmentRule, setSegmentRule] = useState<SegmentRule>(EMPTY_SEGMENT_RULE);
  const [creatingSegment, setCreatingSegment] = useState(false);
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
          setPreviewError(err instanceof ApiError && err.message ? err.message : "Failed to preview recipients");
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
            : `${item.displayName || item.mailboxEmail} (${item.mailboxEmail}) - sending via ${item.mailProvider} is not supported yet`,
        };
      });
    }
    return telegramChannels.map((item) => ({ value: item.id, label: item.displayName, disabled: false }));
  }, [channel, emailChannels, telegramChannels]);

  const replyInboxUntouched = !replyInboxId || replyInboxId === autoInboxId;

  const htmlToPlainText = (raw: string): string =>
    raw
      .replace(/<br\s*\/?>/gi, "\n")
      .replace(/<\/(p|div|li|h[1-6])>/gi, "\n")
      .replace(/<[^>]+>/g, "")
      .replace(/&nbsp;/gi, " ")
      .replace(/\n{3,}/g, "\n\n")
      .trim();

  const handleChannelChange = (next: CampaignChannel) => {
    if (next === "TELEGRAM" && channel === "EMAIL") {
      setBody((prev) => htmlToPlainText(prev));
    }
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
      title: "Discard unsaved changes?",
      content: "Your draft will be lost if you close now.",
      okText: "Discard changes",
      okButtonProps: { danger: true },
      cancelText: "Keep editing",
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
    htmlToPlainText(body).length > 0 &&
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
      toast.success(campaign ? "Campaign saved" : "Draft campaign created");
      onSaved(saved);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to save campaign");
      }
    } finally {
      setSaving(false);
    }
  };

  const openQuickCreateSegment = () => {
    setSegmentDropdownOpen(false);
    setSegmentName("");
    setSegmentRule(EMPTY_SEGMENT_RULE);
    setCreateSegmentOpen(true);
  };

  const handleCreateSegment = async () => {
    const trimmedName = segmentName.trim();
    if (!trimmedName) {
      toast.error("Enter a segment name");
      return;
    }
    const hasIncompleteCondition = (segmentRule.conditions || []).some(
      (cond) =>
        !cond.field ||
        !cond.comparator ||
        (!UNARY_COMPARATORS.has(cond.comparator) &&
          (cond.value === undefined || cond.value === null || String(cond.value).trim() === "")),
    );
    if (hasIncompleteCondition) {
      toast.error("Please fill in all segment condition values");
      return;
    }
    try {
      setCreatingSegment(true);
      const created = await segmentService.createSegment({
        name: trimmedName,
        entityType: "CONTACT",
        rule: segmentRule,
      });
      setSegments((prev) => [created, ...prev]);
      setSegmentId(created.id);
      setCreateSegmentOpen(false);
      toast.success("Segment created and selected");
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to create segment — check the conditions");
      }
    } finally {
      setCreatingSegment(false);
    }
  };

  const skippedEntries = preview
    ? (Object.entries(preview.skipped) as [RecipientSkipReason, number][]).filter(([, count]) => count > 0)
    : [];

  return (
    <>
    <Drawer
      open={open}
      onClose={requestClose}
      width={720}
      title={campaign ? "Edit campaign" : "Create campaign"}
      destroyOnHidden
      footer={
        <div className="flex justify-end gap-2">
          <Button onClick={requestClose}>Cancel</Button>
          <Button type="primary" loading={saving} disabled={!canSave} onClick={handleSave}>
            Save draft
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
          <Field label="Campaign name" required>
            <Input value={name} maxLength={150} onChange={(e) => setName(e.target.value)} placeholder="e.g. November promotion" />
          </Field>

          <Field
            label="Channel"
            required
            hint={!canSendEmail ? "Requires 'Can send outbound emails from custom addresses' permission to send Email campaigns." : undefined}
          >
            <Radio.Group value={channel} onChange={(e) => handleChannelChange(e.target.value)} disabled={!!campaign}>
              <Radio.Button value="EMAIL" disabled={!canSendEmail}>
                Email
              </Radio.Button>
              <Radio.Button value="TELEGRAM">Telegram</Radio.Button>
            </Radio.Group>
          </Field>

          <Field
            label={channel === "EMAIL" ? "Send from email channel" : "Send via Telegram bot"}
            required
            hint={channel === "EMAIL" ? "Currently only IMAP/SMTP connected mailboxes are supported for sending." : undefined}
          >
            <Select
              className="w-full"
              value={channelId}
              onChange={handleSenderChange}
              options={channelOptions}
              placeholder={channelOptions.length ? "Select a sender channel" : "No active channels available"}
            />
          </Field>

          <Field label="Audience (contact segment)" required>
            <Select
              className="w-full"
              showSearch
              optionFilterProp="label"
              open={segmentDropdownOpen}
              onOpenChange={setSegmentDropdownOpen}
              value={segmentId}
              onChange={setSegmentId}
              options={segments.map((item) => ({ value: item.id, label: item.name }))}
              placeholder={segments.length ? "Select a segment" : "No segments available"}
              notFoundContent={
                segments.length === 0 ? (
                  <div className="flex flex-col items-center gap-2 py-4 px-3 text-center">
                    <div className="text-xs text-slate-400">No contact segments yet.</div>
                    {canManageSegments ? (
                      <Button
                        type="primary"
                        size="small"
                        icon={<PlusOutlined />}
                        onMouseDown={(e) => e.preventDefault()}
                        onClick={openQuickCreateSegment}
                      >
                        Create new segment
                      </Button>
                    ) : (
                      <div className="text-[11px] text-slate-500">
                        Contact an administrator to create a contact segment.
                      </div>
                    )}
                  </div>
                ) : (
                  <div className="py-3 text-center text-xs text-slate-400">No matching segments found</div>
                )
              }
              popupRender={(menu) => (
                <>
                  {menu}
                  {canManageSegments && segments.length > 0 && (
                    <>
                      <Divider className="my-1.5" />
                      <div className="px-1 pb-1">
                        <Button
                          type="text"
                          size="small"
                          block
                          icon={<PlusOutlined />}
                          className="flex items-center justify-start text-orange-400 hover:text-orange-300"
                          onMouseDown={(e) => e.preventDefault()}
                          onClick={openQuickCreateSegment}
                        >
                          Create new segment
                        </Button>
                      </div>
                    </>
                  )}
                </>
              )}
            />
            {previewing && <div className="mt-2 text-xs text-slate-400">Calculating recipients...</div>}
            {previewError && <Alert className="mt-2" type="error" showIcon message={previewError} />}
            {preview && !previewing && (
              <div className="mt-2 rounded-lg border border-white/10 bg-white/5 px-3 py-2 text-xs">
                <span className="font-semibold text-white">{preview.eligible}</span> eligible recipients out of{" "}
                {preview.total} contacts.
                {skippedEntries.length > 0 && (
                  <span className="text-slate-400">
                    {" "}
                    Skipped: {skippedEntries.map(([reason, count]) => `${SKIP_REASON_LABELS[reason]} (${count})`).join(", ")}.
                  </span>
                )}
              </div>
            )}
          </Field>

          <Field
            label="Reply inbox"
            hint="Customer replies will be routed to this team inbox queue. Leave empty to use the sender channel's team inbox, or the default inbox if it has none."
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
              placeholder="Default by sender channel"
            />
          </Field>

          {channel === "EMAIL" && (
            <Field label="Subject" required>
              <Input value={subject} maxLength={255} onChange={(e) => setSubject(e.target.value)} />
            </Field>
          )}

          <Field label="Content" required>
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
                  placeholder="Write your email content..."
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
                placeholder="Write your Telegram message..."
              />
            )}
            {unusableEmailVariable && (
              <Alert
                className="mt-2"
                type="warning"
                showIcon
                message="The Email variable is empty for Telegram. Remove {{contact.email}} from the content."
              />
            )}
            {channel === "EMAIL" && (
              <div className="mt-2 text-xs text-slate-400">An unsubscribe link will be automatically appended to the bottom of the email.</div>
            )}
          </Field>
        </div>
      )}
    </Drawer>

    <Modal
      title="Create contact segment"
      open={createSegmentOpen}
      onCancel={() => setCreateSegmentOpen(false)}
      onOk={handleCreateSegment}
      confirmLoading={creatingSegment}
      okText="Create & select"
      cancelText="Cancel"
      width={760}
      destroyOnHidden
    >
      <div className="space-y-4">
        <Form layout="vertical">
          <Form.Item label="Segment name" required>
            <Input
              value={segmentName}
              onChange={(e) => setSegmentName(e.target.value)}
              maxLength={120}
              placeholder="e.g. All customers, VIP contacts..."
            />
          </Form.Item>
        </Form>
        <div>
          <div className="mb-1.5 text-xs font-semibold uppercase tracking-wider text-slate-400">Filter conditions</div>
          {createSegmentOpen && (
            <SegmentRuleBuilder entityType="CONTACT" value={segmentRule} onChange={setSegmentRule} />
          )}
          <div className="mt-2 text-xs text-slate-500">
            Leave conditions empty to target all eligible contacts.
          </div>
        </div>
      </div>
    </Modal>
    </>
  );
}

function Field({
  label,
  hint,
  required,
  children,
}: {
  label: string;
  hint?: string;
  required?: boolean;
  children: React.ReactNode;
}) {
  return (
    <div>
      <div className="mb-1.5 font-medium text-slate-200">
        {label}
        {required && <span className="ml-1 text-rose-400">*</span>}
      </div>
      {children}
      {hint && <div className="mt-1 text-xs text-slate-500">{hint}</div>}
    </div>
  );
}
