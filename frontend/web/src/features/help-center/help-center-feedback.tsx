"use client";

import { useEffect, useState } from "react";
import { knowledgePublicService } from "@/services/knowledge-public.service";

const VISITOR_KEY = "nh.helpCenter.visitorId";
const voteKey = (contentId: string) => `nh.helpCenter.vote.${contentId}`;

type Vote = "helpful" | "not_helpful";

// crypto.randomUUID chỉ có trong secure context (https / localhost); ngoài đó dùng getRandomValues.
function newVisitorId(): string {
  if (typeof crypto.randomUUID === "function") return crypto.randomUUID();
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

// Mã khách ẩn danh giữ trong localStorage: server dùng để mỗi khách chỉ có một phiếu cho mỗi bài.
// Trình duyệt chặn storage thì sinh mã tạm cho lượt này (server vẫn rate limit theo IP).
function visitorId(): string {
  try {
    const existing = window.localStorage.getItem(VISITOR_KEY);
    if (existing) return existing;
    const created = newVisitorId();
    window.localStorage.setItem(VISITOR_KEY, created);
    return created;
  } catch {
    return newVisitorId();
  }
}

function readVote(contentId: string): Vote | null {
  try {
    const value = window.localStorage.getItem(voteKey(contentId));
    return value === "helpful" || value === "not_helpful" ? value : null;
  } catch {
    return null;
  }
}

function saveVote(contentId: string, vote: Vote) {
  try {
    window.localStorage.setItem(voteKey(contentId), vote);
  } catch {
    // Không lưu được thì lần sau chỉ không hiện lại lựa chọn cũ.
  }
}

/** Ghi một lượt xem cho mỗi bài trong một phiên trình duyệt. */
export function useRecordHelpCenterView(tenantId: string, contentId: string, enabled: boolean) {
  useEffect(() => {
    if (!enabled) return;
    const key = `nh.helpCenter.viewed.${contentId}`;
    try {
      if (window.sessionStorage.getItem(key)) return;
      window.sessionStorage.setItem(key, "1");
    } catch {
      // Không có sessionStorage: vẫn ghi, server đã rate limit theo IP.
    }
    knowledgePublicService.recordView(tenantId, contentId).catch(() => {});
  }, [tenantId, contentId, enabled]);
}

export function HelpCenterFeedback({ tenantId, contentId }: { tenantId: string; contentId: string }) {
  const [vote, setVote] = useState<Vote | null>(null);
  const [sending, setSending] = useState(false);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setVote(readVote(contentId));
  }, [contentId]);

  const submit = async (next: Vote) => {
    if (sending || next === vote) return;
    setSending(true);
    setFailed(false);
    try {
      await knowledgePublicService.sendFeedback(tenantId, contentId, visitorId(), next === "helpful");
      setVote(next);
      saveVote(contentId, next);
    } catch {
      setFailed(true);
    } finally {
      setSending(false);
    }
  };

  const buttonClass = (active: boolean) =>
    `rounded-full border px-4 py-1.5 text-sm transition disabled:opacity-60 ${
      active
        ? "border-slate-950 bg-slate-950 text-white"
        : "border-black/15 text-slate-700 hover:border-black/30 hover:bg-slate-50"
    }`;

  return (
    <section className="mt-14 border-t border-black/10 pt-8 text-center" aria-live="polite">
      <p className="text-sm font-medium text-slate-900">
        {vote ? "Thanks for your feedback!" : "Did this answer your question?"}
      </p>
      <div className="mt-4 flex justify-center gap-3">
        <button
          type="button"
          className={buttonClass(vote === "helpful")}
          aria-pressed={vote === "helpful"}
          disabled={sending}
          onClick={() => submit("helpful")}
        >
          <span aria-hidden>👍</span> Yes
        </button>
        <button
          type="button"
          className={buttonClass(vote === "not_helpful")}
          aria-pressed={vote === "not_helpful"}
          disabled={sending}
          onClick={() => submit("not_helpful")}
        >
          <span aria-hidden>👎</span> No
        </button>
      </div>
      {failed && <p className="mt-3 text-xs text-red-600">Couldn&apos;t send your feedback. Please try again later.</p>}
    </section>
  );
}
