import { messageService, type Attachment, type PrivateChatAttachmentLink } from "@/services/message.service";

/**
 * Shared loader for signed attachment links.
 *
 * Opening a conversation renders many messages at once. Requests made within a short window are merged
 * into one batch call (at most BATCH_SIZE messages), and results are cached per message until shortly
 * before the earliest link expires. Every component that shows the same message reuses the same entry.
 */

const BATCH_SIZE = 50;
const BATCH_DELAY_MS = 25;
/** Treat a link as expired this long before the server's expiry, to cover clock skew and slow loads. */
const EXPIRY_MARGIN_MS = 30_000;
/** A message with nothing to sign is checked again after this long. */
const EMPTY_TTL_MS = 30_000;

type Entry = { links: PrivateChatAttachmentLink[]; freshUntil: number };
type Waiter = { resolve: (links: PrivateChatAttachmentLink[]) => void; reject: (error: unknown) => void };

const cache = new Map<string, Entry>();
const inFlight = new Map<string, Promise<PrivateChatAttachmentLink[]>>();
const queue = new Map<string, Waiter[]>();
let timer: ReturnType<typeof setTimeout> | null = null;

function freshUntil(links: PrivateChatAttachmentLink[]) {
  if (links.length === 0) return Date.now() + EMPTY_TTL_MS;
  const earliest = Math.min(...links.map((link) => Date.parse(link.expiresAt) || 0));
  return earliest - EXPIRY_MARGIN_MS;
}

async function flush() {
  timer = null;
  const batch = Array.from(queue.entries()).slice(0, BATCH_SIZE);
  batch.forEach(([id]) => queue.delete(id));
  if (queue.size > 0) timer = setTimeout(flush, 0);
  if (batch.length === 0) return;

  try {
    const result = await messageService.getAttachmentLinksBatch(batch.map(([id]) => id));
    batch.forEach(([id, waiters]) => {
      const links = result[id] ?? [];
      cache.set(id, { links, freshUntil: freshUntil(links) });
      waiters.forEach((waiter) => waiter.resolve(links));
    });
  } catch (error) {
    batch.forEach(([, waiters]) => waiters.forEach((waiter) => waiter.reject(error)));
  }
}

/** Returns cached links while they are fresh; otherwise joins the next batch request. */
export function loadAttachmentLinks(messageId: string, options: { force?: boolean } = {}) {
  const cached = cache.get(messageId);
  if (!options.force && cached && cached.freshUntil > Date.now()) return Promise.resolve(cached.links);
  const pending = inFlight.get(messageId);
  if (pending) return pending;

  const promise = new Promise<PrivateChatAttachmentLink[]>((resolve, reject) => {
    const waiters = queue.get(messageId) ?? [];
    waiters.push({ resolve, reject });
    queue.set(messageId, waiters);
    if (!timer) timer = setTimeout(flush, BATCH_DELAY_MS);
  }).finally(() => inFlight.delete(messageId));
  inFlight.set(messageId, promise);
  return promise;
}

/** The cached links for a message, if they are still fresh. Never triggers a request. */
export function peekAttachmentLinks(messageId: string) {
  const cached = cache.get(messageId);
  return cached && cached.freshUntil > Date.now() ? cached.links : undefined;
}

/**
 * Finds the link for an attachment. Prefer the attachment ID; fall back to the position because inbound
 * media saved before v2 has no ID. A reply copies the original's attachments in order, so the same
 * position works for a quoted attachment looked up against the original message.
 */
export function findAttachmentLink(links: PrivateChatAttachmentLink[] | undefined, attachment: Attachment, index: number) {
  if (!links) return undefined;
  if (attachment.id) {
    const byId = links.find((link) => link.id === attachment.id);
    if (byId) return byId;
  }
  return links.find((link) => link.index === index && (!link.id || !attachment.id));
}

export function isLinkExpired(link: PrivateChatAttachmentLink | undefined) {
  return !link || (Date.parse(link.expiresAt) || 0) - EXPIRY_MARGIN_MS <= Date.now();
}
