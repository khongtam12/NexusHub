import assert from "node:assert/strict";
import { test } from "node:test";
import { findSegmentRuleProblem } from "../src/features/dashboard/contacts/components/segment-rule-builder/validate-rule.ts";

const root = (...conditions) => ({ operator: "AND", conditions });

test("an empty root group is valid and targets every contact", () => {
  assert.equal(findSegmentRuleProblem(root()), null);
});

test("a tag condition needs only a tag", () => {
  assert.equal(findSegmentRuleProblem(root({ type: "TAG", tagId: "tag-1" })), null);
  assert.match(findSegmentRuleProblem(root({ type: "TAG" })), /tag/);
});

test("attribute conditions use key, and IS_SET / IS_NOT_SET need no value", () => {
  assert.equal(findSegmentRuleProblem(root({ type: "ATTRIBUTE", key: "plan", comparator: "IS_SET" })), null);
  assert.equal(findSegmentRuleProblem(root({ type: "ATTRIBUTE", key: "plan", comparator: "IS_NOT_SET" })), null);
  assert.equal(findSegmentRuleProblem(root({ type: "ATTRIBUTE", key: "plan", comparator: "EQUALS", value: "pro" })), null);
  assert.match(findSegmentRuleProblem(root({ type: "ATTRIBUTE", key: "plan", comparator: "EQUALS" })), /fill in/);
  assert.match(findSegmentRuleProblem(root({ type: "ATTRIBUTE", comparator: "EQUALS", value: "x" })), /attribute/);
});

test("field conditions need field, comparator and a value; false and 0 count as values", () => {
  assert.equal(findSegmentRuleProblem(root({ type: "FIELD", field: "name", comparator: "EQUALS", value: "An" })), null);
  assert.equal(findSegmentRuleProblem(root({ type: "FIELD", field: "flag", comparator: "EQUALS", value: false })), null);
  assert.equal(findSegmentRuleProblem(root({ type: "FIELD", field: "score", comparator: "EQUALS", value: 0 })), null);
  assert.match(findSegmentRuleProblem(root({ type: "FIELD", field: "name", comparator: "EQUALS", value: "  " })), /fill in/);
  assert.match(findSegmentRuleProblem(root({ type: "FIELD" })), /field/);
});

test("nested groups are checked inside, and may not be empty", () => {
  assert.equal(findSegmentRuleProblem(root({ operator: "OR", conditions: [{ type: "TAG", tagId: "t" }] })), null);
  assert.match(findSegmentRuleProblem(root({ operator: "OR", conditions: [{ type: "TAG" }] })), /tag/);
  assert.match(findSegmentRuleProblem(root({ operator: "OR", conditions: [] })), /nested group/);
});
