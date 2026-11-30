import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";

import { useMentionAgents } from "../../../hooks/use-mention-agents";
import { MentionRange, MentionableAgent } from "../../../types/mention.types";

interface UseComposerOptions {
  selectedConvId: string;
  replyText: string;
  onChangeReplyText: (text: string) => void;
  /** Trả false nếu gửi thất bại. */
  onSendMessage: (
    files?: File[],
    options?: { isInternal?: boolean; mentionedAgentIds?: string[] }
  ) => void | Promise<boolean | void>;
  externalSelectedFiles?: File[];
  externalOnSelectFiles?: (files: File[]) => void;
  tenantId?: string;
  currentUserRole?: string;
  inboxId?: string;
  sendCommand?: (action: string, topic: string) => void;
  presenceEnabled?: boolean;
}

export function useComposer({
  selectedConvId,
  replyText,
  onChangeReplyText,
  onSendMessage,
  externalSelectedFiles,
  externalOnSelectFiles,
  tenantId,
  currentUserRole,
  inboxId,
  sendCommand,
  presenceEnabled = true,
}: UseComposerOptions) {
  const [internalFiles, setInternalFiles] = useState<File[]>([]);
  const [showEmojiPicker, setShowEmojiPicker] = useState(false);
  const [showMentionPicker, setShowMentionPicker] = useState(false);
  const [mentionRange, setMentionRange] = useState<MentionRange | null>(null);
  const [mentionActiveIndex, setMentionActiveIndex] = useState(0);
  const [selectedMentionIds, setSelectedMentionIds] = useState<string[]>([]);

  const textareaRef = useRef<HTMLTextAreaElement | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const isTypingLocal = useRef(false);
  const sending = useRef(false);
  const composerScope = useRef<object | null>(null);
  const latestExternalFiles = useRef(externalSelectedFiles);
  const typingTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  const { mentionableAgents } = useMentionAgents({
    tenantId,
    query: mentionRange?.query,
    currentUserRole,
    currentTeamInboxId: inboxId,
  });

  // ── Typing presence ──────────────────────────────────────────────────────────

  const handleLocalTyping = () => {
    if (!presenceEnabled) return;
    if (!sendCommand || !selectedConvId) return;

    if (!isTypingLocal.current) {
      isTypingLocal.current = true;
      sendCommand("typing:start", `conversation:${selectedConvId}`);
    }

    if (typingTimeoutRef.current) clearTimeout(typingTimeoutRef.current);

    typingTimeoutRef.current = setTimeout(() => {
      isTypingLocal.current = false;
      sendCommand("typing:stop", `conversation:${selectedConvId}`);
    }, 3000);
  };

  const forceStopLocalTyping = () => {
    if (!presenceEnabled) return;
    if (!sendCommand || !selectedConvId || !isTypingLocal.current) return;
    isTypingLocal.current = false;
    if (typingTimeoutRef.current) clearTimeout(typingTimeoutRef.current);
    sendCommand("typing:stop", `conversation:${selectedConvId}`);
  };

  useEffect(() => {
    return () => {
      if (typingTimeoutRef.current) clearTimeout(typingTimeoutRef.current);
    };
  }, [selectedConvId]);

  // ── Reset khi đổi conversation ────────────────────────────────────────────────

  useLayoutEffect(() => {
    composerScope.current = {};
    return () => { composerScope.current = null; };
  }, [tenantId, selectedConvId]);

  useLayoutEffect(() => {
    latestExternalFiles.current = externalSelectedFiles;
  }, [externalSelectedFiles]);

  useEffect(() => {
    setMentionRange(null);
    setShowMentionPicker(false);
    setMentionActiveIndex(0);
    setSelectedMentionIds([]);
  }, [selectedConvId]);

  // ── Files ────────────────────────────────────────────────────────────────────

  const currentFiles =
    externalSelectedFiles !== undefined ? externalSelectedFiles : internalFiles;

  const setCurrentFiles = (files: File[] | ((prev: File[]) => File[])) => {
    if (externalOnSelectFiles) {
      const nextFiles =
        typeof files === "function"
          ? files(latestExternalFiles.current || [])
          : files;
      latestExternalFiles.current = nextFiles;
      externalOnSelectFiles(nextFiles);
    } else {
      setInternalFiles(files);
    }
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files.length > 0) {
      const newFiles = Array.from(e.target.files);
      setCurrentFiles((prev) => [...prev, ...newFiles]);
    }
  };

  const handlePaste = (e: React.ClipboardEvent) => {
    const items = e.clipboardData?.items;
    if (!items) return;

    const pastedFiles: File[] = [];
    for (let i = 0; i < items.length; i++) {
      const item = items[i];
      if (item.type && item.type.startsWith("image/")) {
        const file = item.getAsFile();
        if (file) {
          const ext = item.type.split("/")[1] || "png";
          const renamedFile = new File(
            [file],
            `screenshot_${Date.now()}.${ext}`,
            { type: item.type }
          );
          pastedFiles.push(renamedFile);
        }
      }
    }

    if (pastedFiles.length > 0) {
      e.preventDefault();
      setCurrentFiles((prev) => [...prev, ...pastedFiles]);
    }
  };

  const handleRemoveFile = (index: number) => {
    setCurrentFiles((prev) => prev.filter((_, i) => i !== index));
  };

  // ── Mentions ─────────────────────────────────────────────────────────────────

  const filteredMentionAgents = useMemo(() => {
    if (!showMentionPicker || !mentionRange) return [];
    const query = mentionRange.query.trim().toLowerCase();
    const baseList = mentionableAgents;

    if (!query) return baseList.slice(0, 8);

    return baseList
      .filter((agent) => {
        const haystack = `${agent.name} ${agent.email || ""}`.toLowerCase();
        return haystack.includes(query);
      })
      .slice(0, 8);
  }, [showMentionPicker, mentionRange, mentionableAgents]);

  useEffect(() => {
    if (mentionActiveIndex >= filteredMentionAgents.length) {
      setMentionActiveIndex(0);
    }
  }, [filteredMentionAgents.length, mentionActiveIndex]);

  const updateMentionState = (text: string, cursorPos: number) => {
    const beforeCursor = text.slice(0, cursorPos);
    const match = beforeCursor.match(/@([^\s@]*)$/);

    if (!match) {
      setShowMentionPicker(false);
      setMentionRange(null);
      setMentionActiveIndex(0);
      return;
    }

    const query = match[1] ?? "";
    const start = cursorPos - match[0].length;
    const end = cursorPos;
    setMentionRange({ start, end, query });
    setShowMentionPicker(true);
    setMentionActiveIndex(0);
  };

  const handleMentionSelect = (agent: MentionableAgent) => {
    if (!mentionRange) return;

    const before = replyText.slice(0, mentionRange.start);
    const after = replyText.slice(mentionRange.end);
    const nextText = `${before}@${agent.name} ${after}`;
    onChangeReplyText(nextText);
    setSelectedMentionIds((prev) =>
      prev.includes(agent.id) ? prev : [...prev, agent.id]
    );
    setShowMentionPicker(false);
    setMentionRange(null);
    setMentionActiveIndex(0);

    requestAnimationFrame(() => {
      const textarea = textareaRef.current;
      if (!textarea) return;
      const nextCursor = before.length + agent.name.length + 2;
      textarea.focus();
      textarea.setSelectionRange(nextCursor, nextCursor);
    });
  };

  // ── Computed ─────────────────────────────────────────────────────────────────

  const isInternal = useMemo(() => {
    return selectedMentionIds.some((id) => {
      const agent = mentionableAgents.find((a) => a.id === id);
      return agent && replyText.includes(`@${agent.name}`);
    });
  }, [selectedMentionIds, replyText, mentionableAgents]);

  // ── Emoji ────────────────────────────────────────────────────────────────────

  const handleSelectEmoji = (emoji: string) => {
    onChangeReplyText(replyText + emoji);
    setShowEmojiPicker(false);
  };

  // ── Send ─────────────────────────────────────────────────────────────────────

  const handleSend = async () => {
    if (sending.current) return false;
    forceStopLocalTyping();
    const activeMentionIds = selectedMentionIds.filter((id) => {
      const agent = mentionableAgents.find((a) => a.id === id);
      return agent && replyText.includes(`@${agent.name}`);
    });

    const sendScope = composerScope.current;
    const filesToSend = currentFiles;
    const restoreFiles = () => {
      if (composerScope.current !== sendScope || !sendScope || !filesToSend.length) return;
      setCurrentFiles((previous) => [
        ...filesToSend.filter((file) => !previous.includes(file)),
        ...previous,
      ]);
    };
    sending.current = true;
    if (filesToSend.length) {
      setCurrentFiles((previous) => previous.filter((file) => !filesToSend.includes(file)));
      if (fileInputRef.current) fileInputRef.current.value = "";
    }

    let result: boolean | void;
    try {
      result = await onSendMessage(filesToSend, {
        isInternal: activeMentionIds.length > 0,
        mentionedAgentIds: activeMentionIds,
      });
    } catch (error) {
      restoreFiles();
      throw error;
    } finally {
      sending.current = false;
    }

    if (result === false) restoreFiles();
    if (result === false || composerScope.current !== sendScope) return false;
    setShowEmojiPicker(false);
    setShowMentionPicker(false);
    setMentionRange(null);
    setMentionActiveIndex(0);
    setSelectedMentionIds([]);
    return result;
  };

  return {
    // state
    showEmojiPicker,
    setShowEmojiPicker,
    showMentionPicker,
    setShowMentionPicker,
    mentionRange,
    setMentionRange,
    mentionActiveIndex,
    setMentionActiveIndex,
    selectedMentionIds,
    // computed
    currentFiles,
    isInternal,
    filteredMentionAgents,
    mentionableAgents,
    // refs
    textareaRef,
    fileInputRef,
    // handlers
    handleFileChange,
    handlePaste,
    handleRemoveFile,
    updateMentionState,
    handleMentionSelect,
    handleSelectEmoji,
    handleSend,
    handleLocalTyping,
  };
}
