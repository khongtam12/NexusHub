import { test } from "node:test";
import assert from "node:assert/strict";
import { applyTable, emptyTable, locateTable } from "../src/features/dashboard/knowledge/lib/markdown-table.ts";

const table = {
  header: ["Plan", "Price", "Notes"],
  dividers: ["---", "---:", "---"],
  rows: [["Standard", "100", "Sales | Support"], ["Plus", "200", ""]],
};
const markdown = "| Plan | Price | Notes |\n| --- | ---: | --- |\n| Standard | 100 | Sales \\| Support |\n| Plus | 200 |  |";
const at = (source, cursor) => locateTable(source, { start: cursor, end: cursor });

test("can insert a three-column table without splitting a line under the caret", () => {
  const source = "Before this line\nAfter this line";
  const result = applyTable(at(source, 6), table);
  assert.equal(result.body, `Before this line\n\n${markdown}\n\nAfter this line`);
  assert.equal(result.body[result.caret], "\n");
});

test("can insert at the start, on a blank line, or at the end", () => {
  assert.equal(applyTable(at("Existing", 0), table).body, `${markdown}\n\nExisting`);
  assert.equal(applyTable(at("Above\n\nBelow", 6), table).body, `Above\n\n${markdown}\n\nBelow`);
  assert.equal(applyTable(at("Existing", 8), table).body, `Existing\n\n${markdown}\n\n`);
  assert.equal(applyTable(at("", 0), table).body, `${markdown}\n\n`);
  assert.equal(emptyTable().header.length, 2);
});

test("edits only the existing table and preserves alignment, pipes, and CRLF", () => {
  const source = `Before\n\n${markdown}\n\nAfter`.replaceAll("\n", "\r\n");
  const target = at(source, source.indexOf("Support"));
  assert.deepEqual(target.table, table);
  const changed = { ...target.table, header: ["Plan", "Price", "Team"] };
  assert.equal(applyTable(target, changed).body, source.replace("Notes", "Team"));
});

test("does not replace selected prose or insert inside a fenced block", () => {
  const source = `Before\n\n${markdown}\n\nAfter`;
  const target = locateTable(source, { start: 0, end: source.indexOf("Support") });
  assert.equal(target.table, undefined);
  assert.ok(applyTable(target, table).body.startsWith(source.slice(0, source.indexOf("After"))));
  const fenced = `~~~md\n${markdown}\n~~~\n\nOutside`;
  assert.equal(at(fenced, fenced.indexOf("Support")), null);
  assert.ok(at(fenced, fenced.indexOf("Outside")));
});
