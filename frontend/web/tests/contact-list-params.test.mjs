import assert from "node:assert/strict";
import { test } from "node:test";
import { buildContactListParams, dayWindowParams } from "../src/features/dashboard/contacts/contact-list-params.ts";

const BAR = { search: "", status: "ANY", type: "ANY", tagId: "ANY" };

test("an untouched filter bar sends no filters", () => {
  assert.deepEqual(buildContactListParams(BAR, null), {
    status: undefined, type: undefined, q: undefined, tagId: undefined,
  });
});

test("filter bar values are sent, search trimmed", () => {
  const params = buildContactListParams(
    { search: "  lan ", status: "ARCHIVED", type: "GUEST", tagId: "tag-1" }, null);
  assert.equal(params.q, "lan");
  assert.equal(params.status, "ARCHIVED");
  assert.equal(params.type, "GUEST");
  assert.equal(params.tagId, "tag-1");
});

test("'Recently active' keeps search, status and tag and adds the activity window", () => {
  const params = buildContactListParams(
    { search: "lan", status: "ACTIVE", type: "ANY", tagId: "tag-1" },
    { key: "active", label: "Recently active", kind: "window", field: "lastActivityAt", days: 7 });
  assert.equal(params.q, "lan");
  assert.equal(params.status, "ACTIVE");
  assert.equal(params.tagId, "tag-1");
  assert.equal(params.activeWithinDays, 7);
  assert.equal(params.createdWithinDays, undefined);
});

test("'New' maps to createdWithinDays", () => {
  assert.deepEqual(
    dayWindowParams({ key: "new", label: "New", kind: "window", field: "createdAt", days: 7 }),
    { createdWithinDays: 7 });
});

test("a 'type' sidebar filter overrides the Type dropdown", () => {
  const params = buildContactListParams(
    { ...BAR, type: "GUEST", search: "a" },
    { key: "all-users", label: "All users", kind: "type", value: "IDENTIFIED" });
  assert.equal(params.type, "IDENTIFIED");
  assert.equal(params.q, "a");
});

test("non-window filters add no day window", () => {
  assert.deepEqual(dayWindowParams({ key: "all", label: "All", kind: "all" }), {});
  assert.deepEqual(dayWindowParams(null), {});
});
