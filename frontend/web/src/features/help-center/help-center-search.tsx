"use client";

import { useEffect, useMemo, useRef, useState, useSyncExternalStore, type RefObject } from "react";
import { useRouter } from "next/navigation";
import { Command } from "cmdk";
import { SearchOutlined } from "@ant-design/icons";
import {
  knowledgePublicService,
  type HelpCenterCategory,
  type PublicContentSummary,
} from "@/services/knowledge-public.service";
import { Highlight } from "./help-center-highlight";
import { articleHref } from "./help-center-shared";

export const MIN_SEARCH_LENGTH = 2;
const DEBOUNCE_MS = 250;
const MAX_SUGGESTIONS = 6;
const SEE_ALL_VALUE = "__see_all__";

/** Focuses the input on ⌘K / Ctrl K anywhere, and on "/" when the reader is not typing somewhere else. */
export function useSearchShortcut(inputRef: RefObject<HTMLInputElement | null>) {
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null;
      const typing =
        target?.isContentEditable || target?.tagName === "INPUT" || target?.tagName === "TEXTAREA" || target?.tagName === "SELECT";
      const commandK = (event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k";
      if (commandK || (event.key === "/" && !typing)) {
        event.preventDefault();
        inputRef.current?.focus();
        inputRef.current?.select();
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [inputRef]);
}

const subscribeNever = () => () => {};

function useIsMac(): boolean {
  return useSyncExternalStore(subscribeNever, () => /Mac|iPhone|iPad/.test(navigator.userAgent), () => false);
}

export function ShortcutHint({ tone }: { tone: "dark" | "light" }) {
  const isMac = useIsMac();
  return (
    <kbd
      aria-hidden
      className={`hidden shrink-0 rounded-md border px-1.5 py-0.5 font-sans text-[11px] font-medium sm:inline-block ${
        tone === "dark" ? "border-white/20 text-white/60" : "border-slate-200 bg-white text-slate-400"
      }`}
    >
      {isMac ? "⌘K" : "Ctrl K"}
    </kbd>
  );
}

interface HelpCenterSearchProps {
  tenantId: string;
}

/** Header search with articles suggested as you type, and a last item that opens the full results page. */
export function HelpCenterSearch({ tenantId }: HelpCenterSearchProps) {
  const router = useRouter();
  const inputRef = useRef<HTMLInputElement>(null);
  const containerRef = useRef<HTMLDivElement>(null);
  const [query, setQuery] = useState("");
  const [open, setOpen] = useState(false);
  const [results, setResults] = useState<{ term: string; items: PublicContentSummary[] } | null>(null);
  const [failed, setFailed] = useState(false);
  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  // Which item is highlighted, remembered per result set: new results start on their first article.
  const [selection, setSelection] = useState<{ key: string; value: string }>({ key: "", value: "" });

  useSearchShortcut(inputRef);

  const term = query.trim();
  const searchable = term.length >= MIN_SEARCH_LENGTH;

  useEffect(() => {
    if (!searchable) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      knowledgePublicService
        .searchContents(tenantId, term, controller.signal)
        .then((items) => {
          setResults({ term, items });
          setFailed(false);
        })
        .catch(() => {
          if (!controller.signal.aborted) setFailed(true);
        });
    }, DEBOUNCE_MS);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [tenantId, term, searchable]);

  // Collection names for the results, loaded the first time the reader searches.
  useEffect(() => {
    if (!open || categories) return;
    knowledgePublicService
      .listCategories(tenantId)
      .then(setCategories)
      .catch(() => setCategories([]));
  }, [open, categories, tenantId]);

  useEffect(() => {
    if (!open) return;
    const onPointerDown = (event: PointerEvent) => {
      if (!containerRef.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", onPointerDown);
    return () => document.removeEventListener("pointerdown", onPointerDown);
  }, [open]);

  const categoryNames = useMemo(
    () => new Map((categories ?? []).map((c) => [c.folderId ?? null, c.name])),
    [categories],
  );

  const items = results && results.term === term ? results.items.slice(0, MAX_SUGGESTIONS) : null;
  const resultsKey = items ? `results:${term}` : `pending:${term}`;
  const selected = selection.key === resultsKey ? selection.value : (items?.[0]?.id ?? SEE_ALL_VALUE);
  const showPanel = open && searchable;

  const goToResultsPage = () => {
    setOpen(false);
    inputRef.current?.blur();
    router.push(`/help/${tenantId}?q=${encodeURIComponent(term)}`);
  };

  const openArticle = (id: string) => {
    setOpen(false);
    setQuery("");
    inputRef.current?.blur();
    router.push(articleHref(tenantId, id));
  };

  return (
    <Command
      ref={containerRef}
      label="Search articles"
      shouldFilter={false}
      loop
      value={selected}
      onValueChange={(value) => setSelection({ key: resultsKey, value })}
      className="relative"
      onKeyDown={(event) => {
        if (event.key === "Escape") {
          setOpen(false);
          inputRef.current?.blur();
        }
      }}
    >
      <div className="flex items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 transition focus-within:border-slate-400 focus-within:bg-white">
        <SearchOutlined className="text-slate-400!" />
        <Command.Input
          ref={inputRef}
          value={query}
          onValueChange={(next) => {
            setQuery(next);
            setOpen(true);
          }}
          onFocus={() => setOpen(true)}
          placeholder="Search for articles…"
          className="w-full bg-transparent text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none"
        />
        <ShortcutHint tone="light" />
      </div>

      {showPanel && (
        <div className="absolute inset-x-0 top-full z-40 mt-2 overflow-hidden rounded-xl border border-slate-200 bg-white shadow-xl">
          <Command.List className="max-h-[min(28rem,70vh)] overflow-y-auto p-1.5">
            {failed ? (
              <p className="px-3 py-6 text-center text-sm text-slate-500">Search is unavailable right now.</p>
            ) : items === null ? (
              <Command.Loading>
                <p className="px-3 py-6 text-center text-sm text-slate-400">Searching…</p>
              </Command.Loading>
            ) : items.length === 0 ? (
              <p className="px-3 py-6 text-center text-sm text-slate-500">
                No articles match &ldquo;{term}&rdquo;
              </p>
            ) : (
              items.map((item) => {
                const collection = categoryNames.get(item.folderId ?? null);
                return (
                  <Command.Item
                    key={item.id}
                    value={item.id}
                    onSelect={() => openArticle(item.id)}
                    className="cursor-pointer rounded-lg px-3 py-2.5 data-[selected=true]:bg-slate-100"
                  >
                    <p className="truncate text-sm font-medium text-slate-900">
                      <Highlight text={item.title} term={term} />
                    </p>
                    {item.snippet && (
                      <p className="mt-0.5 line-clamp-2 text-xs leading-5 text-slate-500">
                        <Highlight text={item.snippet} term={term} />
                      </p>
                    )}
                    {collection && <p className="mt-1 text-[11px] font-medium text-slate-400">{collection}</p>}
                  </Command.Item>
                );
              })
            )}
            {!failed && (
              <Command.Item
                value={SEE_ALL_VALUE}
                onSelect={goToResultsPage}
                className="mt-1 cursor-pointer rounded-lg border-t border-slate-100 px-3 py-2.5 text-sm text-slate-600 data-[selected=true]:bg-slate-100 data-[selected=true]:text-slate-950"
              >
                See all results for &ldquo;{term}&rdquo;
              </Command.Item>
            )}
          </Command.List>
        </div>
      )}
    </Command>
  );
}
