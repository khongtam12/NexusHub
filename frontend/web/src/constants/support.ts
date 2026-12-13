export const SUPPORT_EMAIL =
  process.env.NEXT_PUBLIC_SUPPORT_EMAIL?.trim() || "support@nexushub.io";

interface SupportMailtoOptions {
  subject?: string;
  tenantId?: string | null;
  planName?: string | null;
  status?: string | null;
}

export function buildSupportMailto({
  subject,
  tenantId,
  planName,
  status,
}: SupportMailtoOptions = {}): string {
  const resolvedSubject =
    subject ||
    (tenantId
      ? `Workspace Subscription Support (${tenantId})`
      : "NexusHub Subscription Support");

  const lines = [
    "Hello NexusHub Support,",
    "",
    "I need assistance with my workspace subscription.",
    "",
    `Workspace ID: ${tenantId || "N/A"}`,
    ...(planName ? [`Plan: ${planName}`] : []),
    ...(status ? [`Status: ${status}`] : []),
    "",
    "Details:",
  ];

  const query = `subject=${encodeURIComponent(resolvedSubject)}&body=${encodeURIComponent(lines.join("\n"))}`;

  return `mailto:${SUPPORT_EMAIL}?${query}`;
}

