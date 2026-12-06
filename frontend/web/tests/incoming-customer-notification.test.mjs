import assert from "node:assert/strict";
import { test } from "node:test";
import { shouldNotifyIncomingCustomer } from "../src/components/notifications/incoming-customer-notification.ts";

test("only the customer event can alert during the Fin handoff sequence", () => {
  const customerMessage = { senderType: "CUSTOMER", direction: "INBOUND", senderId: "contact" };
  const note = { senderType: "BOT", direction: "INTERNAL", isInternal: true };
  const notice = { senderType: "BOT", direction: "OUTBOUND", isInternal: false };
  assert.deepEqual(
    [customerMessage, note, notice].filter((message) => shouldNotifyIncomingCustomer(message, "agent")),
    [customerMessage],
  );
});

test("customer payloads also work with snake case keys or missing legacy direction", () => {
  assert.equal(shouldNotifyIncomingCustomer({ sender_type: "customer", direction: "inbound" }, "agent"), true);
  assert.equal(shouldNotifyIncomingCustomer({ senderType: "CUSTOMER" }, "agent"), true);
});

test("staff, system, unknown, and misrouted events do not create customer alerts", () => {
  for (const message of [
    { senderType: "AGENT" },
    { senderType: "AI" },
    { senderType: "SYSTEM" },
    { direction: "INBOUND" },
    { senderType: "CUSTOMER", direction: "OUTBOUND" },
    { senderType: "CUSTOMER", direction: "INTERNAL" },
    { senderType: "CUSTOMER", is_internal: true },
    { senderType: "CUSTOMER", sender_id: "agent" },
  ]) {
    assert.equal(shouldNotifyIncomingCustomer(message, "agent"), false);
  }
});
