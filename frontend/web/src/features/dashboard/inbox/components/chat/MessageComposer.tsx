"use client";

import { RefObject, useEffect, useLayoutEffect, useRef } from "react";
import dynamic from "next/dynamic";
import { Theme, EmojiStyle, EmojiClickData } from "emoji-picker-react";
import { Message } from "@/services/message.service";
import type { Macro } from "@/services/macro.service";
import { MacroPicker } from "@/features/dashboard/macros/components/macro-picker";
import { MacroActionChips } from "@/features/dashboard/macros/components/macro-action-chips";
import { useComposerMacroSession } from "@/features/dashboard/macros/hooks/use-composer-macro-session";
import type { ComposerMacroProps } from "@/features/dashboard/macros/types";
import { useSlashPicker } from "@/features/dashboard/macros/hooks/use-slash-picker";
import { findSlashQuery } from "@/features/dashboard/macros/utils/macro-slash";
import { renderBody } from "@/features/dashboard/macros/utils/macro-tokens";
import { MentionableAgent } from "../../types/mention.types";
import { MentionAutocomplete } from "./mention-autocomplete";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";

const EmojiPicker = dynamic(() => import("emoji-picker-react"), {
  ssr: false,
  loading: () => (
    <div className="flex items-center justify-center h-64 w-80 bg-[#1a1f2c] border border-white/10 rounded-2xl text-xs text-slate-400 shadow-2xl">
      <span className="animate-spin mr-2">?</span> Loading emoji picker...
    </div>
  ),
});

interface MessageComposerProps {
  replyText: string;
  onChangeReplyText: (text: string) => void;
  // State từ useComposer
  showEmojiPicker: boolean;
  setShowEmojiPicker: (v: boolean) => void;
  showMentionPicker: boolean;
  setShowMentionPicker: (v: boolean) => void;
  setMentionRange: (v: null) => void;
  mentionActiveIndex: number;
  setMentionActiveIndex: (v: number | ((prev: number) => number)) => void;
  currentFiles: File[];
  isInternal: boolean;
  selectedMentionIds: string[];
  filteredMentionAgents: MentionableAgent[];
  textareaRef: RefObject<HTMLTextAreaElement | null>;
  fileInputRef: RefObject<HTMLInputElement | null>;
  // Handlers
  handleFileChange: (e: React.ChangeEvent<HTMLInputElement>) => void;
  handlePaste: (e: React.ClipboardEvent) => void;
  handleDrop: (e: React.DragEvent<HTMLTextAreaElement>) => void;
  attachmentAccept: string;
  handleRemoveFile: (index: number) => void;
  updateMentionState: (text: string, cursorPos: number) => void;
  handleMentionSelect: (agent: MentionableAgent) => void;
  handleSelectEmoji: (emoji: string) => void;
  /** Trả false nếu gửi thất bại (khi đó action của macro chưa chạy). */
  handleSend: () => Promise<boolean | void> | void;
  handleLocalTyping: () => void;
  // Reply
  replyingToMessage?: Message | null;
  onCancelReply?: () => void;
  // Presence
  typerAgents: Array<{ id?: string; name?: string } | undefined>;
  presenceEnabled?: boolean;
  // Macros (gõ "/" để chèn)
  macro: ComposerMacroProps;
}

export function MessageComposer({
  replyText,
  onChangeReplyText,
  showEmojiPicker,
  setShowEmojiPicker,
  showMentionPicker,
  setShowMentionPicker,
  setMentionRange,
  mentionActiveIndex,
  setMentionActiveIndex,
  currentFiles,
  isInternal,
  selectedMentionIds,
  filteredMentionAgents,
  textareaRef,
  fileInputRef,
  handleFileChange,
  handlePaste,
  handleDrop,
  attachmentAccept,
  handleRemoveFile,
  updateMentionState,
  handleMentionSelect,
  handleSelectEmoji,
  handleSend,
  handleLocalTyping,
  replyingToMessage,
  onCancelReply,
  typerAgents,
  presenceEnabled = true,
  macro,
}: MessageComposerProps) {
  const { can } = usePermissions();
  const canReplyToCustomer = can(PERMISSIONS.inbox.replyConversations);
  const replyBlocked = !isInternal && !canReplyToCustomer;
  const slash = useSlashPicker(macro.macros);
  const { onOpen: onMacroPickerOpen } = macro;
  const macroSession = useComposerMacroSession(macro);

  /** Gửi tin; thành công thì chạy action của macro đã chèn và ghi nhận lượt dùng. */
  const sendMessage = async () => {
    if (replyBlocked) return;
    let sent: boolean | void;
    try {
      sent = await handleSend();
    } catch (err) {
      console.error("Failed to send message", err);
      return;
    }
    if (sent === false) return;
    await macroSession.flushAfterSend();
  };

  useEffect(() => {
    if (slash.visible) onMacroPickerOpen();
  }, [slash.visible, onMacroPickerOpen]);

  // Đặt con trỏ ngay sau khi textarea nhận giá trị mới (trước phím kế tiếp),
  // tránh trường hợp gõ nhanh làm ký tự đầu tiên bị chèn sai chỗ.
  const pendingCursorRef = useRef<number | null>(null);
  useLayoutEffect(() => {
    const cursor = pendingCursorRef.current;
    if (cursor === null) return;
    pendingCursorRef.current = null;
    const textarea = textareaRef.current;
    if (!textarea) return;
    textarea.focus();
    textarea.setSelectionRange(cursor, cursor);
  }, [replyText, textareaRef]);

  /** Tính lại lệnh "/" theo vị trí con trỏ trong textarea. */
  const updateSlashState = (text: string, cursor: number) => {
    const match = findSlashQuery(text.slice(0, cursor));
    slash.update(match ? { from: match.start, to: cursor, query: match.query } : null);
  };

  /**
   * Thay đoạn "/từ-khoá" bằng nội dung macro đã thay biến (tin nhắn chưa được gửi).
   * Macro chỉ có action thì chỉ xoá "/từ-khoá" và chạy action ngay.
   */
  const insertMacro = (selected: Macro) => {
    const range = slash.range;
    if (!range) return;
    const rendered = renderBody(selected.body, macro.values);
    const nextText = replyText.slice(0, range.from) + rendered + replyText.slice(range.to);
    pendingCursorRef.current = range.from + rendered.length;
    onChangeReplyText(nextText);
    slash.close();
    setShowMentionPicker(false);
    setMentionRange(null);
    macroSession.onMacroUsed(selected);
  };

  /** Nút macro trên toolbar: chèn "/" tại con trỏ để mở picker (dùng chung luồng với gõ tay). */
  const openMacroPicker = () => {
    const textarea = textareaRef.current;
    const cursor = textarea?.selectionStart ?? replyText.length;
    const before = replyText.slice(0, cursor);
    const insert = before && !/\s$/.test(before) ? " /" : "/";
    const nextText = before + insert + replyText.slice(cursor);
    const nextCursor = cursor + insert.length;
    pendingCursorRef.current = nextCursor;
    onChangeReplyText(nextText);
    setShowEmojiPicker(false);
    updateSlashState(nextText, nextCursor);
  };

  const getTypingIndicatorText = () => {
    if (typerAgents.length === 0) return "";
    if (typerAgents.length === 1)
      return `${typerAgents[0]?.name || "A teammate"} is typing...`;
    if (typerAgents.length === 2)
      return `${typerAgents[0]?.name || "A teammate"} and ${typerAgents[1]?.name || "a teammate"} are typing...`;
    return `${typerAgents.length} teammates are typing...`;
  };

  return (
    <div className="border-t border-white/[0.06] p-3 bg-[#11151E] shrink-0 relative">
      {/* Active Reply Preview Banner */}
      {replyingToMessage && (
        <div className="flex items-center justify-between p-2 mb-2 rounded-xl bg-[#1c2230] border border-indigo-500/30 text-xs text-white shadow-lg animate-in fade-in duration-150">
          <div className="flex flex-col truncate pr-2">
            <div className="flex items-center gap-1.5 text-[11px] font-bold text-indigo-300">
              <span>💬</span>
              <span>Replying to {replyingToMessage.sender_name || "customer"}</span>
            </div>
            <div className="truncate text-slate-300/90 italic text-[11px] mt-0.5">
              &quot;{replyingToMessage.content}&quot;
            </div>
          </div>
          <button
            onClick={onCancelReply}
            className="h-5 w-5 shrink-0 rounded-full hover:bg-white/10 text-slate-400 hover:text-white flex items-center justify-center font-bold text-xs transition cursor-pointer"
            title="Cancel reply"
          >
            ✕
          </button>
        </div>
      )}

      {/* Hidden Multiple File Input */}
      <input
        type="file"
        ref={fileInputRef}
        onChange={handleFileChange}
        className="hidden"
        multiple
        accept={attachmentAccept}
      />

      {/* Emoji Picker Popover */}
      <div
        className={`absolute bottom-14 left-3 z-30 shadow-2xl rounded-2xl overflow-hidden border border-white/10 ${
          showEmojiPicker ? "block" : "hidden"
        }`}
      >
        <EmojiPicker
          theme={Theme.DARK}
          emojiStyle={EmojiStyle.NATIVE}
          searchPlaceHolder="Search emoji..."
          width={320}
          height={380}
          onEmojiClick={(emojiData: EmojiClickData) => {
            handleSelectEmoji(emojiData.emoji);
          }}
        />
      </div>

      {/* Teammate typing indicator */}
      {presenceEnabled && typerAgents.length > 0 && (
        <div className="text-[11px] text-amber-400 py-1 px-3 bg-amber-500/5 rounded-t-lg border-t border-x border-amber-500/10 animate-in slide-in-from-bottom duration-150 flex items-center gap-1.5 -mb-1 relative z-10 w-fit ml-2">
          <span className="inline-block h-1.5 w-1.5 rounded-full bg-amber-400 animate-pulse" />
          <span>💬 {getTypingIndicatorText()}</span>
        </div>
      )}

      {/* Input Card */}
      <div
        className={[
          "relative flex flex-col rounded-xl bg-[#181E2B] border transition-all duration-200 p-2 shadow-inner",
          isInternal
            ? "border-amber-500/35 focus-within:border-amber-500/55 focus-within:ring-1 focus-within:ring-amber-500/25"
            : "border-white/[0.09] focus-within:border-blue-500/50 focus-within:ring-1 focus-within:ring-blue-500/25",
        ].join(" ")}
      >
        {/* Mention badge */}
        {isInternal && selectedMentionIds.length > 0 && (
          <div className="mb-2 flex items-center">
            <span className="ml-auto rounded-full border border-amber-500/20 bg-amber-500/10 px-2 py-0.5 text-[10px] font-semibold text-amber-200">
              {selectedMentionIds.length} mention
            </span>
          </div>
        )}

        {/* Action của macro sẽ chạy sau khi gửi */}
        <MacroActionChips
          className="mb-2"
          actions={macroSession.pendingActions}
          describe={macro.describeAction}
          onRemove={macroSession.removeAction}
        />

        {/* Selected Files Preview Badges */}
        {currentFiles.length > 0 && (
          <div className="flex flex-wrap gap-1.5 mb-2 pb-1.5 border-b border-white/5 max-h-24 overflow-y-auto no-scrollbar">
            {currentFiles.map((file, idx) => (
              <div
                key={`${file.name}-${idx}`}
                className="flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-sky-500/15 border border-sky-500/30 text-[11px] text-sky-300 max-w-xs truncate"
              >
                <span className="text-xs">📎</span>
                <span className="truncate font-medium">{file.name}</span>
                <span className="text-[9px] text-slate-400">
                  ({(file.size / 1024).toFixed(0)}KB)
                </span>
                <button
                  onClick={() => handleRemoveFile(idx)}
                  className="text-slate-400 hover:text-red-400 font-bold ml-1"
                  title="Remove file"
                >
                  ✕
                </button>
              </div>
            ))}
          </div>
        )}

        <div className="relative">
          {/* Textarea */}
          <textarea
            ref={textareaRef}
            value={replyText}
            onChange={(e) => {
              const nextValue = e.target.value;
              const cursor = e.currentTarget.selectionStart ?? nextValue.length;
              onChangeReplyText(nextValue);
              updateMentionState(nextValue, cursor);
              updateSlashState(nextValue, cursor);
              handleLocalTyping();
            }}
            onClick={(e) => {
              const cursor = e.currentTarget.selectionStart ?? replyText.length;
              updateMentionState(replyText, cursor);
              updateSlashState(replyText, cursor);
            }}
            onKeyUp={(e) => {
              if (
                e.key !== "ArrowDown" &&
                e.key !== "ArrowUp" &&
                e.key !== "Enter" &&
                e.key !== "Tab" &&
                e.key !== "Escape"
              ) {
                const cursor = e.currentTarget.selectionStart ?? replyText.length;
                updateMentionState(replyText, cursor);
                updateSlashState(replyText, cursor);
              }
            }}
            onBlur={() => slash.close()}
            onKeyDown={(e) => {
              // Picker macro được ưu tiên trước gợi ý @mention.
              if (!(e.key === "Enter" && e.shiftKey)) {
                const result = slash.handleKey(e.key);
                if (result.type === "handled") {
                  e.preventDefault();
                  return;
                }
                if (result.type === "select") {
                  e.preventDefault();
                  insertMacro(result.macro);
                  return;
                }
              }

              if (showMentionPicker && filteredMentionAgents.length > 0) {
                if (e.key === "ArrowDown") {
                  e.preventDefault();
                  setMentionActiveIndex(
                    (prev) => (prev + 1) % filteredMentionAgents.length
                  );
                  return;
                }
                if (e.key === "ArrowUp") {
                  e.preventDefault();
                  setMentionActiveIndex(
                    (prev) =>
                      (prev - 1 + filteredMentionAgents.length) %
                      filteredMentionAgents.length
                  );
                  return;
                }
                if (e.key === "Enter" && !e.shiftKey) {
                  e.preventDefault();
                  handleMentionSelect(
                    filteredMentionAgents[mentionActiveIndex] ||
                      filteredMentionAgents[0]
                  );
                  return;
                }
                if (e.key === "Escape") {
                  e.preventDefault();
                  setShowMentionPicker(false);
                  setMentionRange(null);
                  return;
                }
              }

              if (e.key === "Enter" && !e.shiftKey) {
                e.preventDefault();
                void sendMessage();
              }
            }}
            disabled={replyBlocked}
            onPaste={handlePaste}
            onDragOver={(event) => {
              if (!replyBlocked && event.dataTransfer.types.includes("Files")) event.preventDefault();
            }}
            onDrop={replyBlocked ? undefined : handleDrop}
            placeholder={
              replyBlocked
                ? "You do not have permission to reply to customers. Switch to Internal Note to collaborate with teammates."
                : isInternal
                  ? "Write an internal note... (type @ to mention a teammate)"
                  : "Type a reply... (press Enter to send)"
            }
            rows={2}
            className="w-full bg-transparent p-1 text-xs placeholder-slate-500 outline-none resize-none text-white leading-relaxed no-scrollbar disabled:cursor-not-allowed disabled:opacity-60"
          />

          <MentionAutocomplete
            visible={!slash.visible && showMentionPicker && filteredMentionAgents.length > 0}
            agents={filteredMentionAgents}
            activeIndex={mentionActiveIndex}
            onSelect={handleMentionSelect}
          />

          {slash.visible && slash.range && (
            <MacroPicker
              className="absolute bottom-full left-0 mb-2"
              items={slash.items}
              activeIndex={slash.activeIndex}
              query={slash.range.query}
              loading={macro.loading}
              values={macro.values}
              onSelect={insertMacro}
              onActiveChange={slash.setActiveIndex}
              describeAction={macro.describeAction}
              conversationId={macro.conversationId}
            />
          )}
        </div>

        {/* Bottom Toolbar */}
        <div className="flex justify-between items-center pt-1 mt-1 border-t border-white/5">
          <div className="flex items-center gap-1">
            <button
              onClick={() => fileInputRef.current?.click()}
              className="flex items-center gap-1 px-2 py-1 rounded-lg text-slate-400 hover:text-white hover:bg-white/10 text-xs transition cursor-pointer"
              title="Attach files"
            >
              <span>📎</span>
              <span className="text-[11px] font-medium hidden sm:inline">Attach</span>
            </button>

            <button
              onClick={() => {
                setShowEmojiPicker(!showEmojiPicker);
                slash.close();
              }}
              className="h-7 w-7 rounded-lg text-slate-400 hover:text-yellow-400 hover:bg-white/10 flex items-center justify-center text-xs transition cursor-pointer"
              title="Emoji"
            >
              🙂
            </button>

            <button
              type="button"
              // Giữ focus và vị trí con trỏ trong textarea.
              onMouseDown={(e) => e.preventDefault()}
              onClick={openMacroPicker}
              className="h-7 px-2 rounded-lg text-slate-400 hover:text-sky-400 hover:bg-white/10 flex items-center justify-center gap-1 text-xs transition cursor-pointer"
              title="Insert macro (type / in the composer)"
            >
              <span className="font-mono font-bold">/</span>
              <span className="text-[11px] font-medium hidden sm:inline">Macro</span>
            </button>
          </div>

          <button
            onClick={() => void sendMessage()}
            disabled={replyBlocked || (!replyText.trim() && currentFiles.length === 0)}
            className={[
              "h-7 px-3.5 rounded-lg text-xs font-bold transition flex items-center gap-1 active:scale-95 shadow-sm",
              !replyBlocked && (replyText.trim() || currentFiles.length > 0)
                ? isInternal
                  ? "bg-amber-500 text-white hover:bg-amber-400 shadow-amber-500/20 cursor-pointer"
                  : "bg-sky-500 text-white hover:bg-sky-400 shadow-sky-500/20 cursor-pointer"
                : "bg-white/5 text-slate-500 cursor-not-allowed",
            ].join(" ")}
          >
            <span>{isInternal ? "Save note" : "Send"}</span>
            <span className="text-[10px]">➔</span>
          </button>
        </div>
      </div>
    </div>
  );
}
