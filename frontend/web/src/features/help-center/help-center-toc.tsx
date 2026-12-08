"use client";

import { useEffect, useState, type ComponentPropsWithoutRef, type RefObject } from "react";
import { LinkOutlined } from "@ant-design/icons";
import type { ExtraProps } from "react-markdown";

export interface ArticleHeading {
  id: string;
  text: string;
  /** 0 for the top heading level used in the article, 1 for the level below it. */
  depth: 0 | 1;
}

/** Below this many headings an article is short enough to read without a table of contents. */
const MIN_HEADINGS = 2;
/** Distance from the viewport top at which a heading counts as the one being read (sticky header + margin). */
const ACTIVE_OFFSET_PX = 112;
const ANCHOR_ATTR = "data-heading-anchor";

/**
 * Headings that `rehype-slug` gave an id, read from the rendered article. The top two heading levels the
 * article actually uses are kept, so bodies written with `#` sections work like those written with `##`.
 * Also scrolls to the URL hash once the article is on the page: the browser tried before it was loaded.
 */
export function useArticleHeadings(containerRef: RefObject<HTMLElement | null>, body: string | undefined) {
  const [headings, setHeadings] = useState<ArticleHeading[]>([]);

  useEffect(() => {
    const container = containerRef.current;
    if (!container || !body) {
      setHeadings([]);
      return;
    }
    const elements = Array.from(container.querySelectorAll<HTMLHeadingElement>("h1[id], h2[id], h3[id]"));
    const levels = elements.map((el) => Number(el.tagName.slice(1)));
    const topLevel = Math.min(...levels);
    setHeadings(
      elements
        .map((el, i) => ({ el, level: levels[i] }))
        .filter(({ level }) => level <= topLevel + 1)
        .map(({ el, level }) => ({ id: el.id, text: headingText(el), depth: level === topLevel ? 0 : 1 })),
    );

    const hash = decodeURIComponent(window.location.hash.slice(1));
    if (hash) document.getElementById(hash)?.scrollIntoView();
  }, [containerRef, body]);

  return headings;
}

function headingText(el: HTMLElement): string {
  const clone = el.cloneNode(true) as HTMLElement;
  clone.querySelectorAll(`[${ANCHOR_ATTR}]`).forEach((node) => node.remove());
  return clone.textContent?.trim() ?? "";
}

/** Markdown heading renderers that add a "link to this section" anchor on hover. */
function headingWithAnchor(Tag: "h1" | "h2" | "h3") {
  function HeadingWithAnchor({ node, id, children, ...rest }: ComponentPropsWithoutRef<"h2"> & ExtraProps) {
    void node;
    return (
      <Tag id={id} className="group relative" {...rest}>
        {children}
        {id && (
          <a
            href={`#${id}`}
            {...{ [ANCHOR_ATTR]: "" }}
            aria-label="Link to this section"
            className="ml-2 inline-flex align-middle text-base text-slate-300 no-underline! opacity-0 transition hover:text-slate-600 focus:opacity-100 group-hover:opacity-100"
          >
            <LinkOutlined />
          </a>
        )}
      </Tag>
    );
  }
  return HeadingWithAnchor;
}

export const headingAnchorComponents = {
  h1: headingWithAnchor("h1"),
  h2: headingWithAnchor("h2"),
  h3: headingWithAnchor("h3"),
};

function useActiveHeading(headings: ArticleHeading[]): string | null {
  const [activeId, setActiveId] = useState<string | null>(null);

  useEffect(() => {
    if (headings.length === 0) return;
    let frame = 0;
    const update = () => {
      frame = 0;
      let current: string | null = headings[0].id;
      for (const heading of headings) {
        const el = document.getElementById(heading.id);
        if (el && el.getBoundingClientRect().top <= ACTIVE_OFFSET_PX) current = heading.id;
      }
      const atBottom = window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 2;
      setActiveId(atBottom ? headings[headings.length - 1].id : current);
    };
    const schedule = () => {
      if (!frame) frame = requestAnimationFrame(update);
    };
    update();
    window.addEventListener("scroll", schedule, { passive: true });
    window.addEventListener("resize", schedule);
    return () => {
      window.removeEventListener("scroll", schedule);
      window.removeEventListener("resize", schedule);
      if (frame) cancelAnimationFrame(frame);
    };
  }, [headings]);

  return activeId;
}

/** "On this page": the article's sections, with the one being read highlighted. */
export function HelpCenterToc({ headings }: { headings: ArticleHeading[] }) {
  const activeId = useActiveHeading(headings);
  if (headings.length < MIN_HEADINGS) return null;

  return (
    <nav aria-label="On this page" className="sticky top-24 max-h-[calc(100vh-7rem)] overflow-y-auto pb-8">
      <p className="text-xs font-semibold uppercase tracking-wider text-slate-400">On this page</p>
      <ul className="mt-3 space-y-0.5 border-l border-slate-200">
        {headings.map((heading) => {
          const isActive = heading.id === activeId;
          return (
            <li key={heading.id}>
              <a
                href={`#${heading.id}`}
                aria-current={isActive ? "location" : undefined}
                className={`-ml-px block border-l-2 py-1 pr-2 text-sm leading-5 transition ${
                  heading.depth === 1 ? "pl-6" : "pl-3"
                } ${
                  isActive
                    ? "border-slate-950 font-medium text-slate-950"
                    : "border-transparent text-slate-500 hover:border-slate-300 hover:text-slate-900"
                }`}
              >
                <span className="line-clamp-2">{heading.text}</span>
              </a>
            </li>
          );
        })}
      </ul>
    </nav>
  );
}
