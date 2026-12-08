"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { Drawer } from "antd";
import { DownOutlined, MenuOutlined, RightOutlined } from "@ant-design/icons";
import type { HelpCenterCategory, PublicContentSummary } from "@/services/knowledge-public.service";
import { articleHref, collectionHref, sortByPublishedDesc } from "./help-center-shared";

interface HelpCenterSidebarProps {
  tenantId: string;
  categories: HelpCenterCategory[];
  contents: PublicContentSummary[];
  /** Folder of the page being read; `null` is "Uncategorized", `undefined` means none is open. */
  activeFolderId?: string | null;
  activeContentId?: string;
}

/** Collections with their articles: a sticky column on wide screens, a drawer behind a button elsewhere. */
export function HelpCenterSidebar(props: HelpCenterSidebarProps) {
  const [drawerOpen, setDrawerOpen] = useState(false);

  return (
    <>
      <aside className="hidden lg:block print:hidden" aria-label="Help Center navigation">
        <div className="sticky top-24 max-h-[calc(100vh-7rem)] overflow-y-auto pb-8 pr-2">
          <SidebarTree {...props} />
        </div>
      </aside>

      <div className="mb-6 lg:hidden print:hidden">
        <button
          type="button"
          onClick={() => setDrawerOpen(true)}
          className="inline-flex items-center gap-2 rounded-lg border border-slate-200 px-3 py-2 text-sm font-medium text-slate-700 transition hover:border-slate-300 hover:text-slate-950"
        >
          <MenuOutlined className="text-xs" />
          Browse articles
        </button>
        <Drawer
          title="Browse articles"
          placement="left"
          open={drawerOpen}
          onClose={() => setDrawerOpen(false)}
          size={320}
          styles={{ body: { padding: "12px 16px" } }}
        >
          <SidebarTree {...props} onNavigate={() => setDrawerOpen(false)} />
        </Drawer>
      </div>
    </>
  );
}

function SidebarTree({
  tenantId,
  categories,
  contents,
  activeFolderId,
  activeContentId,
  onNavigate,
}: HelpCenterSidebarProps & { onNavigate?: () => void }) {
  const activeKey = activeFolderId === undefined ? undefined : folderKey(activeFolderId);
  const [expanded, setExpanded] = useState<Set<string>>(() => new Set(activeKey ? [activeKey] : []));

  const articlesByFolder = useMemo(() => {
    const groups = new Map<string, PublicContentSummary[]>();
    for (const content of sortByPublishedDesc(contents)) {
      const key = folderKey(content.folderId ?? null);
      groups.set(key, [...(groups.get(key) ?? []), content]);
    }
    return groups;
  }, [contents]);

  const toggle = (key: string) =>
    setExpanded((current) => {
      const next = new Set(current);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });

  return (
    <nav>
      <p className="px-2 text-xs font-semibold uppercase tracking-wider text-slate-400">Collections</p>
      <ul className="mt-3 space-y-0.5">
        {categories.map((category) => {
          const key = folderKey(category.folderId);
          const isOpen = expanded.has(key);
          const isActiveCollection = key === activeKey;
          const articles = articlesByFolder.get(key) ?? [];
          const listId = `help-sidebar-${key}`;
          return (
            <li key={key}>
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  onClick={() => toggle(key)}
                  aria-expanded={isOpen}
                  aria-controls={listId}
                  aria-label={`${isOpen ? "Collapse" : "Expand"} ${category.name}`}
                  className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md text-slate-400 transition hover:bg-slate-100 hover:text-slate-700"
                >
                  {isOpen ? <DownOutlined className="text-[10px]" /> : <RightOutlined className="text-[10px]" />}
                </button>
                <Link
                  href={collectionHref(tenantId, category.folderId)}
                  onClick={onNavigate}
                  aria-current={isActiveCollection && !activeContentId ? "page" : undefined}
                  className={`min-w-0 flex-1 truncate rounded-md px-2 py-1.5 text-sm transition hover:bg-slate-100 ${
                    isActiveCollection ? "font-semibold text-slate-950!" : "text-slate-700! hover:text-slate-950!"
                  }`}
                >
                  {category.name}
                </Link>
              </div>
              {isOpen && articles.length > 0 && (
                <ul id={listId} className="mb-2 ml-[0.875rem] mt-0.5 space-y-0.5 border-l border-slate-200 pl-3">
                  {articles.map((article) => {
                    const isCurrent = article.id === activeContentId;
                    return (
                      <li key={article.id}>
                        <Link
                          href={articleHref(tenantId, article.id)}
                          onClick={onNavigate}
                          aria-current={isCurrent ? "page" : undefined}
                          className={`-ml-[13px] block border-l-2 py-1.5 pl-3 pr-2 text-sm leading-5 transition ${
                            isCurrent
                              ? "border-slate-950 font-medium text-slate-950!"
                              : "border-transparent text-slate-600! hover:border-slate-300 hover:text-slate-950!"
                          }`}
                        >
                          <span className="line-clamp-2">{article.title}</span>
                        </Link>
                      </li>
                    );
                  })}
                </ul>
              )}
            </li>
          );
        })}
      </ul>
    </nav>
  );
}

function folderKey(folderId: string | null): string {
  return folderId ?? "uncategorized";
}
