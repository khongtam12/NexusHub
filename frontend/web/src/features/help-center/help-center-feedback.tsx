"use client";

import { useEffect, useState } from "react";
import {
  HELP_CENTER_FEEDBACK_COMMENT_MAX,
  HELP_CENTER_FEEDBACK_REASONS,
  type HelpCenterFeedbackReason,
} from "@/constants/help-center-feedback";
import { knowledgePublicService } from "@/services/knowledge-public.service";
import { useAuthStore } from "@/stores/auth-store";

const VISITOR_KEY = "nh.helpCenter.visitorId";
const voteKey = (contentId: string) => `nh.helpCenter.vote.${contentId}`;
const detailsKey = (contentId: string) => `nh.helpCenter.voteDetails.${contentId}`;

type Vote = "helpful" | "not_helpful";

function newVisitorId(): string {
  if (typeof crypto.randomUUID === "function") return crypto.randomUUID();
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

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
    if (vote === "helpful") window.localStorage.removeItem(detailsKey(contentId));
  } catch {
  }
}

function readDetailsSent(contentId: string): boolean {
  try {
    return window.localStorage.getItem(detailsKey(contentId)) === "1";
  } catch {
    return false;
  }
}

function saveDetailsSent(contentId: string) {
  try {
    window.localStorage.setItem(detailsKey(contentId), "1");
  } catch {
  }
}

export function useRecordHelpCenterView(tenantId: string, contentId: string, enabled: boolean) {
  useEffect(() => {
    if (!enabled || useAuthStore.getState().isAuthenticated) return;
    const key = `nh.helpCenter.viewed.${contentId}`;
    try {
      if (window.sessionStorage.getItem(key)) return;
      window.sessionStorage.setItem(key, "1");
    } catch {
    }
    knowledgePublicService.recordView(tenantId, contentId).catch(() => {});
  }, [tenantId, contentId, enabled]);
}

export function HelpCenterFeedback({ tenantId, contentId }: { tenantId: string; contentId: string }) {
  const [vote, setVote] = useState<Vote | null>(null);
  const [detailsSent, setDetailsSent] = useState(false);
  const [reason, setReason] = useState<HelpCenterFeedbackReason | null>(null);
  const [comment, setComment] = useState("");
  const [sending, setSending] = useState(false);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setVote(readVote(contentId));
    setDetailsSent(readDetailsSent(contentId));
  }, [contentId]);

  const submit = async (next: Vote) => {
    if (sending || next === vote) return;
    setSending(true);
    setFailed(false);
    try {
      await knowledgePublicService.sendFeedback(tenantId, contentId, visitorId(), next === "helpful");
      setVote(next);
      saveVote(contentId, next);
      setDetailsSent(false);
      setReason(null);
      setComment("");
    } catch {
      setFailed(true);
    } finally {
      setSending(false);
    }
  };

  const submitDetails = async () => {
    const trimmed = comment.trim();
    if (sending || (!reason && !trimmed)) return;
    setSending(true);
    setFailed(false);
    try {
      await knowledgePublicService.sendFeedback(tenantId, contentId, visitorId(), false, {
        reason,
        comment: trimmed || null,
      });
      setDetailsSent(true);
      saveDetailsSent(contentId);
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

  const askDetails = vote === "not_helpful" && !detailsSent;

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
      {askDetails && (
        <div className="mx-auto mt-6 max-w-md text-left">
          <p className="text-sm text-slate-700">What was wrong with this article?</p>
          <div className="mt-3 flex flex-wrap gap-2">
            {HELP_CENTER_FEEDBACK_REASONS.map((option) => (
              <button
                key={option.value}
                type="button"
                className={`${buttonClass(reason === option.value)} px-3 py-1 text-xs`}
                aria-pressed={reason === option.value}
                disabled={sending}
                onClick={() => setReason(reason === option.value ? null : option.value)}
              >
                {option.label}
              </button>
            ))}
          </div>
          <label className="mt-4 block text-xs text-slate-600" htmlFor={`hc-feedback-comment-${contentId}`}>
            Anything else? (optional)
          </label>
          <textarea
            id={`hc-feedback-comment-${contentId}`}
            className="mt-1 w-full rounded-lg border border-black/15 px-3 py-2 text-sm text-slate-900 outline-none focus:border-black/40"
            rows={3}
            maxLength={HELP_CENTER_FEEDBACK_COMMENT_MAX}
            value={comment}
            disabled={sending}
            onChange={(event) => setComment(event.target.value)}
          />
          <div className="mt-2 flex items-center justify-between">
            <span className="text-[11px] text-slate-400">
              {comment.length}/{HELP_CENTER_FEEDBACK_COMMENT_MAX}
            </span>
            <button
              type="button"
              className={buttonClass(true)}
              disabled={sending || (!reason && !comment.trim())}
              onClick={submitDetails}
            >
              Send
            </button>
          </div>
        </div>
      )}
      {vote === "not_helpful" && detailsSent && (
        <p className="mt-4 text-xs text-slate-500">Thanks, we&apos;ll use this to improve the article.</p>
      )}
      {failed && <p className="mt-3 text-xs text-red-600">Couldn&apos;t send your feedback. Please try again later.</p>}
    </section>
  );
}
