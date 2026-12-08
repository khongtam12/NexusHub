import assert from "node:assert/strict";
import { test } from "node:test";
import { normalizeWidgetOrigins } from "../src/features/dashboard/settings/components/channels/components/webwidget/widget-origins.ts";

test("keeps only the origin of full website URLs", () => {
  assert.equal(normalizeWidgetOrigins("http://localhost:3001/en?lang=en#chat"), "http://localhost:3001");
  assert.equal(normalizeWidgetOrigins("shop.example.com/a?next=https://other.example"), "https://shop.example.com");
});

test("accepts legacy host entries and keeps distinct origins", () => {
  assert.equal(
    normalizeWidgetOrigins("localhost:3001/en, http://localhost:3001/ja, https://shop.example.com:443, www.shop.example.com, [::1]:3001/en"),
    "http://localhost:3001, https://shop.example.com, https://www.shop.example.com, http://[::1]:3001",
  );
});

test("rejects invalid entries instead of silently dropping them", () => {
  for (const input of ["", "localhost:3001,", "https://*.example.com", "ftp://example.com/a", "https://user:pass@example.com/a", "https://@example.com", "http://localhost:0/en", "http://localhost:65536/en", "https:///example.com", "https://example.com:"]) {
    assert.equal(normalizeWidgetOrigins(input), null, input);
  }
});
