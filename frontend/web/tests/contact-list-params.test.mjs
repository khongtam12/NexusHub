import assert from "node:assert/strict";
import { test } from "node:test";
import { buildContactListParams, dayWindowParams } from "../src/features/dashboard/contacts/contact-list-params.ts";

const BAR = { search: "", status: "ANY", type: "ANY", tagIds: [] };

test("an untouched filter bar sends no filters", () => {
  assert.deepEqual(buildContactListParams(BAR, null), {
    status: undefined, type: undefined, q: undefined, tagIds: undefined,
  });
});

test("filter bar values are sent, search trimmed", () => {
  const params = buildContactListParams(
    { search: "  lan ", status: "ARCHIVED", type: "GUEST", tagIds: ["tag-1", "tag-2"] }, null);
  assert.equal(params.q, "lan");
  assert.equal(params.status, "ARCHIVED");
  assert.equal(params.type, "GUEST");
  assert.deepEqual(params.tagIds, ["tag-1", "tag-2"]);
});

test("'Recently active' keeps search, status and tag and adds the activity window", () => {
  const params = buildContactListParams(
    { search: "lan", status: "ACTIVE", type: "ANY", tagIds: ["tag-1", "tag-2"] },
    { key: "active", label: "Recently active", kind: "window", field: "lastActivityAt", days: 7 });
  assert.equal(params.q, "lan");
  assert.equal(params.status, "ACTIVE");
  assert.deepEqual(params.tagIds, ["tag-1", "tag-2"]);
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
    { key: "all-users", label: "Identified", kind: "type", value: "IDENTIFIED" });
  assert.equal(params.type, "IDENTIFIED");
  assert.equal(params.q, "a");
});

test("non-window filters add no day window", () => {
  assert.deepEqual(dayWindowParams({ key: "all", label: "All", kind: "all" }), {});
  assert.deepEqual(dayWindowParams(null), {});
});
