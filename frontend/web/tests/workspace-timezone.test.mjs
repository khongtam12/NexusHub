import assert from "node:assert/strict";
import { test } from "node:test";
import { createWorkspaceSettingsCache } from "../src/utils/workspace-settings-cache.ts";
import { formatInboxTimestamp, formatWorkspaceTimestamp, isSupportedTimeZone, workspaceDayKey } from "../src/utils/workspace-time.ts";

test("a timestamp keeps its instant across timezone and day boundaries", () => {
  const value = "2026-12-08T17:30:00Z";
  assert.equal(formatInboxTimestamp(value, "Asia/Ho_Chi_Minh"), "00:30 (09/12)");
  assert.equal(formatInboxTimestamp(value, "Asia/Tokyo"), "02:30 (09/12)");
  assert.equal(formatInboxTimestamp(value, "Europe/London"), "17:30 (08/12)");
  assert.equal(formatInboxTimestamp("2026-12-08T09:30:00-08:00", "Asia/Tokyo"), "02:30 (09/12)");
  assert.equal(formatInboxTimestamp("2026-12-08T17:30:00", "Asia/Tokyo"), "02:30 (09/12)");
  assert.equal(formatInboxTimestamp("2026-07-08T17:30:00Z", "Europe/London"), "18:30 (08/07)");
});

test("only supported named zones are used for rendering", () => {
  assert.equal(isSupportedTimeZone("Europe/London"), true);
  assert.equal(isSupportedTimeZone("UTC"), true);
  assert.equal(isSupportedTimeZone("Asia/Unknown"), false);
  assert.equal(isSupportedTimeZone("+07:00"), false);
  assert.equal(isSupportedTimeZone(undefined), false);
});

test("dashboard dates and conversation groups use the same workspace calendar day", () => {
  const timestamp = "2026-12-08T17:30:00Z";
  const dateOptions = { year: "numeric", month: "short", day: "numeric" };
  assert.equal(workspaceDayKey(timestamp, "Asia/Tokyo"), "2026-12-09");
  assert.equal(workspaceDayKey(timestamp, "Europe/London"), "2026-12-08");
  assert.equal(formatWorkspaceTimestamp(timestamp, "Asia/Tokyo", "en-US", dateOptions), "Dec 9, 2026");
  assert.equal(formatWorkspaceTimestamp(timestamp, "Europe/London", "en-US", dateOptions), "Dec 8, 2026");
  assert.equal(workspaceDayKey("2026-12-08T09:30:00-08:00", "Asia/Tokyo"), "2026-12-09");
  assert.equal(workspaceDayKey("2026-12-08 17:30:00", "Asia/Tokyo"), "2026-12-09");
});

test("date-only values do not shift to a different day or acquire a time", () => {
  for (const timezone of ["America/Los_Angeles", "Asia/Tokyo"]) {
    assert.equal(workspaceDayKey("2026-12-09", timezone), "2026-12-09");
    assert.equal(formatWorkspaceTimestamp("2026-12-09", timezone, "en-US"), "12/9/2026");
  }
  assert.equal(workspaceDayKey("invalid timestamp", "UTC"), null);
  assert.equal(formatWorkspaceTimestamp("invalid timestamp", "UTC"), "—");
});

test("concurrent readers share one request, and Save wins over a stale GET", async () => {
  const cache = createWorkspaceSettingsCache();
  let finish;
  const first = cache.load("owner/workspace-a", () => new Promise((resolve) => { finish = resolve; }));
  const second = cache.load("owner/workspace-a", () => assert.fail("unexpected duplicate GET"));
  assert.equal(first, second);

  const seen = [];
  const unsubscribe = cache.subscribe("owner/workspace-a", () => seen.push(cache.get("owner/workspace-a")));
  cache.publish("owner/workspace-b", "Europe/London");
  cache.publish("owner/workspace-a", "Asia/Tokyo");
  finish("Asia/Ho_Chi_Minh");

  assert.equal(await first, "Asia/Tokyo");
  assert.deepEqual(seen, ["Asia/Tokyo"]);
  assert.equal(cache.get("owner/workspace-b"), "Europe/London");
  assert.equal(cache.get("other-user/workspace-a"), null);
  unsubscribe();
});

test("a failed read preserves the saved value and allows a retry", async () => {
  const cache = createWorkspaceSettingsCache(0);
  cache.publish("owner/workspace-a", "Asia/Tokyo");
  await assert.rejects(cache.load("owner/workspace-a", async () => { throw new Error("offline"); }));
  assert.equal(cache.get("owner/workspace-a"), "Asia/Tokyo");
  await cache.load("owner/workspace-a", async () => "Europe/London");
  assert.equal(cache.get("owner/workspace-a"), "Europe/London");
});
