"use client";

import { RefObject } from "react";
import dynamic from "next/dynamic";
import { Theme, EmojiStyle, EmojiClickData } from "emoji-picker-react";
import { Message } from "@/services/message.service";
import { MentionableAgent } from "../../types/mention.types";
import { MentionAutocomplete } from "./mention-autocomplete";

const EmojiPicker = dynamic(() => import("emoji-picker-react"), {
  ssr: false,
  loading: () => (
    <div className="flex items-center justify-center h-64 w-80 bg-[#1a1f2c] border border-white/10 rounded-2xl text-xs text-slate-400 shadow-2xl">
      <span className="animate-spin mr-2">?</span> Loading emoji picker...
    </div>
  ),
});

const QUICK_REPLIES = [
  "Hello! How can I help you?",
  "Could you share a bit more information?",
  "Thanks for reaching out! We will check and get back to you shortly.",
  "We have noted this issue and are working on it.",
];

interface MessageComposerProps {
  replyText: string;
  onChangeReplyText: (text: string) => void;
  // State từ useComposer
  showEmojiPicker: boolean;
  setShowEmojiPicker: (v: boolean) => void;
  showQuickReplies: boolean;
  setShowQuickReplies: (v: boolean) => void;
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
  handleRemoveFile: (index: number) => void;
  updateMentionState: (text: string, cursorPos: number) => void;
  handleMentionSelect: (agent: MentionableAgent) => void;
  handleSelectEmoji: (emoji: string) => void;
  handleSelectQuickReply: (text: string) => void;
  handleSend: () => void;
  handleLocalTyping: () => void;
  // Reply
  replyingToMessage?: Message | null;
  onCancelReply?: () => void;
  // Presence
  typerAgents: Array<{ id?: string; name?: string } | undefined>;
  presenceEnabled?: boolean;
}

export function MessageComposer({
  replyText,
  onChangeReplyText,
  showEmojiPicker,
  setShowEmojiPicker,
  showQuickReplies,
  setShowQuickReplies,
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
  handleRemoveFile,
  updateMentionState,
  handleMentionSelect,
  handleSelectEmoji,
  handleSelectQuickReply,
  handleSend,
  handleLocalTyping,
  replyingToMessage,
  onCancelReply,
  typerAgents,
  presenceEnabled = true,
}: MessageComposerProps) {
  const getTypingIndicatorText = () => {
    if (typerAgents.length === 0) return "";
    if (typerAgents.length === 1)
      return `${typerAgents[0]?.name || "A teammate"} is typing...`;
    if (typerAgents.length === 2)
      return `${typerAgents[0]?.name || "A teammate"} and ${typerAgents[1]?.name || "a teammate"} are typing...`;
    return `${typerAgents.length} teammates are typing...`;
  };

  return (
    <div className="border-t border-white/5 p-3 bg-[#0d1017] shrink-0 relative">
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
        accept="image/*,.pdf,.doc,.docx,.png,.jpg,.jpeg,.gif"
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

      {/* Quick Replies Popover */}
      {showQuickReplies && (
        <div className="absolute bottom-14 left-10 z-30 bg-[#1a1f2c] border border-white/10 rounded-xl p-2.5 shadow-2xl w-72">
          <div className="text-[11px] text-slate-400 font-semibold mb-2 flex justify-between items-center px-1">
            <span>Quick replies</span>
            <button
              onClick={() => setShowQuickReplies(false)}
              className="hover:text-white font-bold"
            >
              ✕
            </button>
          </div>
          <div className="space-y-1 max-h-48 overflow-y-auto no-scrollbar">
            {QUICK_REPLIES.map((reply, idx) => (
              <button
                key={idx}
                onClick={() => handleSelectQuickReply(reply)}
                className="w-full text-left text-xs text-slate-300 hover:text-white hover:bg-white/10 p-2 rounded-lg transition border border-transparent hover:border-white/5 truncate"
              >
                {reply}
              </button>
            ))}
          </div>
        </div>
      )}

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
          "relative flex flex-col rounded-xl bg-[#151923] border transition-all duration-200 p-2 shadow-inner",
          isInternal
            ? "border-amber-500/30 focus-within:border-amber-500/50 focus-within:ring-1 focus-within:ring-amber-500/30"
            : "border-white/10 focus-within:border-sky-500/50 focus-within:ring-1 focus-within:ring-sky-500/30",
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
              onChangeReplyText(nextValue);
              updateMentionState(
                nextValue,
                e.currentTarget.selectionStart ?? nextValue.length
              );
              handleLocalTyping();
            }}
            onClick={(e) => {
              updateMentionState(
                replyText,
                e.currentTarget.selectionStart ?? replyText.length
              );
            }}
            onKeyUp={(e) => {
              if (
                e.key !== "ArrowDown" &&
                e.key !== "ArrowUp" &&
                e.key !== "Enter"
              ) {
                updateMentionState(
                  replyText,
                  e.currentTarget.selectionStart ?? replyText.length
                );
              }
            }}
            onKeyDown={(e) => {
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
                handleSend();
              }
            }}
            onPaste={handlePaste}
            placeholder={
              isInternal
                ? "Write an internal note... (type @ to mention a teammate)"
                : "Type a reply... (press Enter to send)"
            }
            rows={2}
            className="w-full bg-transparent p-1 text-xs placeholder-slate-500 outline-none resize-none text-white leading-relaxed no-scrollbar"
          />

          <MentionAutocomplete
            visible={showMentionPicker && filteredMentionAgents.length > 0}
            agents={filteredMentionAgents}
            activeIndex={mentionActiveIndex}
            onSelect={handleMentionSelect}
          />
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
                setShowQuickReplies(false);
              }}
              className="h-7 w-7 rounded-lg text-slate-400 hover:text-yellow-400 hover:bg-white/10 flex items-center justify-center text-xs transition cursor-pointer"
              title="Emoji"
            >
              🙂
            </button>

            <button
              onClick={() => {
                setShowQuickReplies(!showQuickReplies);
                setShowEmojiPicker(false);
              }}
              className="h-7 w-7 rounded-lg text-slate-400 hover:text-sky-400 hover:bg-white/10 flex items-center justify-center text-xs transition cursor-pointer"
              title="Quick replies"
            >
              💡
            </button>
          </div>

          <button
            onClick={handleSend}
            disabled={!replyText.trim() && currentFiles.length === 0}
            className={[
              "h-7 px-3.5 rounded-lg text-xs font-bold transition flex items-center gap-1 cursor-pointer active:scale-95 shadow-sm",
              replyText.trim() || currentFiles.length > 0
                ? isInternal
                  ? "bg-amber-500 text-white hover:bg-amber-400 shadow-amber-500/20"
                  : "bg-sky-500 text-white hover:bg-sky-400 shadow-sky-500/20"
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
