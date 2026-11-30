import assert from "node:assert/strict";
import { test } from "node:test";
import { chatAttachmentAccept, chatUploadProblem } from "../src/services/chat-upload-policy.ts";

test("Office stays selectable for Messenger, Telegram, Zalo and internal notes, but not Instagram", () => {
  for (const extension of ["xlsx", "docx", "pptx"]) {
    const file = new File(["fixture"], `document.${extension}`);
    for (const channel of ["FB_MESSENGER", "TELEGRAM", "ZALO_BOT", undefined]) {
      assert.ok(chatAttachmentAccept(channel).split(",").includes(`.${extension}`));
      assert.equal(chatUploadProblem([file], channel), null);
    }
    assert.ok(!chatAttachmentAccept("INSTAGRAM").split(",").includes(`.${extension}`));
    assert.match(chatUploadProblem([file], "INSTAGRAM"), /Instagram/);
  }
});

test("channel exclusions and the common allowlist apply before upload", () => {
  assert.equal(chatUploadProblem([new File(["fixture"], "picture.png")], "instagram"), null);
  assert.match(chatUploadProblem([new File(["fixture"], "clip.webm")], "ZALO_BOT"), /Zalo/);
  assert.match(chatUploadProblem([new File(["fixture"], "picture.svg")], "FB_MESSENGER"), /not a supported file type/);
});
