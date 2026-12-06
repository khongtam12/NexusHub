interface RealtimeMessage {
  direction?: unknown;
  senderType?: unknown;
  sender_type?: unknown;
  senderId?: unknown;
  sender_id?: unknown;
  isInternal?: unknown;
  is_internal?: unknown;
}

export function shouldNotifyIncomingCustomer(
  message: RealtimeMessage,
  currentUserId: string,
): boolean {
  const senderType = String(message.senderType || message.sender_type || "").trim().toUpperCase();
  const direction = String(message.direction || "").trim().toUpperCase();

  if (message.isInternal === true || message.is_internal === true) return false;
  if (senderType !== "CUSTOMER" || (direction !== "" && direction !== "INBOUND")) return false;

  return !currentUserId ||
    (message.senderId !== currentUserId && message.sender_id !== currentUserId);
}
