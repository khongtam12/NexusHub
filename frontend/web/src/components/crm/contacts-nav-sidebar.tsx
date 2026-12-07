"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { Input, Popover } from "antd";
import { PlusOutlined, SearchOutlined } from "@ant-design/icons";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useHiddenBuiltinSegments } from "@/hooks/use-hidden-builtin-segments";
import { useWorkspaceSettings } from "@/hooks/use-workspace-settings";
import { contactService } from "@/services/contact.service";
import { companyService } from "@/services/company.service";
import { segmentService, type SegmentResponse } from "@/services/segment.service";
import { PEOPLE_BUILTIN_FILTERS, COMPANY_BUILTIN_FILTERS, type BuiltinFilter } from "@/features/dashboard/contacts/builtin-filters";
import { dayWindowParams } from "@/features/dashboard/contacts/contact-list-params";

interface NavRow {
  key: string;
  label: string;
  href: string;
  count: number | null;
}

function peopleHref(opts: { builtin?: string; segmentId?: string }) {
  if (opts.segmentId) return `/dashboard/contacts?segmentId=${opts.segmentId}`;
  if (opts.builtin) return `/dashboard/contacts?builtin=${opts.builtin}`;
  return "/dashboard/contacts";
}

function companiesHref(opts: { builtin?: string; segmentId?: string }) {
  if (opts.segmentId) return `/dashboard/companies?segmentId=${opts.segmentId}`;
  if (opts.builtin) return `/dashboard/companies?builtin=${opts.builtin}`;
  return "/dashboard/companies";
}

async function countForBuiltin(entityType: "CONTACT" | "COMPANY", filter: BuiltinFilter, tenantId: string): Promise<number> {
  if (filter.kind === "type") {
    if (entityType !== "CONTACT") return 0;
    const page = await contactService
      .listContacts({ tenantId, type: filter.value, size: 1 })
      .catch(() => null);
    return page?.totalElements ?? 0;
  }
  if (filter.kind === "window") {
    if (entityType !== "CONTACT") return 0;
    const page = await contactService
      .listContacts({ tenantId, ...dayWindowParams(filter), size: 1 })
      .catch(() => null);
    return page?.totalElements ?? 0;
  }
  if (filter.kind === "all") {
    if (entityType === "CONTACT") {
      const page = await contactService.listContacts({ tenantId, size: 1 }).catch(() => null);
      return page?.totalElements ?? 0;
    }
    const page = await companyService.listCompanies({ size: 1 }).catch(() => null);
    return page?.totalElements ?? 0;
  }
  const page = await segmentService
    .previewRule({ entityType, rule: filter.rule }, { size: 1 })
    .catch(() => null);
  return page?.totalElements ?? 0;
}

function NavGroup({
  title,
  icon,
  expanded,
  onToggleExpand,
  rootHref,
  rows,
  isActive,
  onOpenCreatePopover,
  createPopoverContent,
}: {
  title: string;
  icon: React.ReactNode;
  expanded: boolean;
  onToggleExpand: () => void;
  rootHref: string;
  rows: NavRow[];
  isActive: (href: string) => boolean;
  onOpenCreatePopover: boolean;
  createPopoverContent: React.ReactNode;
}) {
  return (
    <div className="mb-2">
      <div className="flex items-center gap-1 px-1 py-1">
        <button
          type="button"
          onClick={onToggleExpand}
          className="flex h-4 w-4 shrink-0 items-center justify-center text-slate-500 hover:text-white"
        >
          <svg
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={3}
            className={`h-2.5 w-2.5 transition-transform ${expanded ? "rotate-90" : ""}`}
          >
            <path strokeLinecap="round" strokeLinejoin="round" d="M9 6l6 6-6 6" />
          </svg>
        </button>
        <Link
          href={rootHref}
          className="flex flex-1 items-center gap-2 text-xs font-bold uppercase tracking-wider text-slate-300 hover:text-white"
        >
          {icon}
          {title}
        </Link>
        {onOpenCreatePopover && (
          <Popover trigger="click" placement="bottomLeft" content={createPopoverContent}>
            <button
              type="button"
              className="flex h-5 w-5 shrink-0 items-center justify-center rounded text-slate-500 hover:bg-white/10 hover:text-white"
            >
              <PlusOutlined className="text-[10px]" />
            </button>
          </Popover>
        )}
      </div>

      {expanded && (
        <nav className="space-y-0.5 pl-6">
          {rows.map((row) => (
            <Link
              key={row.key}
              href={row.href}
              className={`flex items-center justify-between rounded-lg px-3 py-1.5 text-sm font-medium transition ${
                isActive(row.href)
                  ? "bg-orange-500/10 text-orange-300"
                  : "text-slate-300 hover:bg-white/5 hover:text-white"
              }`}
            >
              <span className="truncate">{row.label}</span>
              <span className="shrink-0 text-xs text-slate-500">{row.count ?? ""}</span>
            </Link>
          ))}
        </nav>
      )}
    </div>
  );
}

function QuickPickerContent({
  builtinFilters,
  segments,
  hrefFor,
  manageHref,
}: {
  builtinFilters: BuiltinFilter[];
  segments: SegmentResponse[];
  hrefFor: (opts: { builtin?: string; segmentId?: string }) => string;
  manageHref: string;
}) {
  const [search, setSearch] = useState("");
  const q = search.trim().toLowerCase();
  const filteredBuiltins = builtinFilters.filter((f) => f.label.toLowerCase().includes(q));
  const filteredSegments = segments.filter((s) => s.name.toLowerCase().includes(q));

  return (
    <div className="w-64">
      <Input
        prefix={<SearchOutlined className="text-slate-500" />}
        placeholder="Search segments"
        value={search}
        onChange={(e) => setSearch(e.target.value)}
        className="mb-2"
      />
      <div className="max-h-72 overflow-y-auto">
        {filteredBuiltins.map((f) => (
          <Link
            key={f.key}
            href={hrefFor({ builtin: f.key })}
            className="block rounded px-2 py-1.5 text-sm text-slate-200 hover:bg-white/5"
          >
            {f.label}
          </Link>
        ))}
        {filteredSegments.map((s) => (
          <Link
            key={s.id}
            href={hrefFor({ segmentId: s.id })}
            className="block rounded px-2 py-1.5 text-sm text-slate-200 hover:bg-white/5"
          >
            {s.name}
          </Link>
        ))}
      </div>
      <Link
        href={manageHref}
        className="mt-2 block border-t border-white/10 pt-2 text-center text-xs font-semibold text-orange-300 hover:text-orange-200"
      >
        Manage segments
      </Link>
    </div>
  );
}

export function ContactsNavSidebar() {
  const activeTenantId = useActiveWorkspace();
  const { enableCompanies } = useWorkspaceSettings();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const activeBuiltin = searchParams.get("builtin");
  const activeSegmentId = searchParams.get("segmentId");

  const [peopleExpanded, setPeopleExpanded] = useState(true);
  const [companiesExpanded, setCompaniesExpanded] = useState(true);
  const { hiddenKeys: hiddenPeopleKeys } = useHiddenBuiltinSegments("CONTACT");
  const { hiddenKeys: hiddenCompanyKeys } = useHiddenBuiltinSegments("COMPANY");
  const [peopleSegments, setPeopleSegments] = useState<SegmentResponse[]>([]);
  const [companySegments, setCompanySegments] = useState<SegmentResponse[]>([]);
  const [segmentCounts, setSegmentCounts] = useState<Record<string, number>>({});
  const [builtinCounts, setBuiltinCounts] = useState<Record<string, number>>({});

  const loadAll = useCallback(async () => {
    if (!activeTenantId) {
      setPeopleSegments([]);
      setCompanySegments([]);
      return;
    }
    const [people, companies] = await Promise.all([
      segmentService.listSegments("CONTACT").catch(() => []),
      segmentService.listSegments("COMPANY").catch(() => []),
    ]);
    setPeopleSegments(people);
    setCompanySegments(companies);

    const allSegments = [...people, ...companies];
    const segCountEntries = await Promise.all(
      allSegments.map(async (s) => [s.id, await segmentService.getCount(s.id).catch(() => 0)] as const)
    );
    setSegmentCounts(Object.fromEntries(segCountEntries));

    const builtinEntries = await Promise.all([
      ...PEOPLE_BUILTIN_FILTERS.map(
        async (f) => [`people:${f.key}`, await countForBuiltin("CONTACT", f, activeTenantId)] as const
      ),
      ...COMPANY_BUILTIN_FILTERS.map(
        async (f) => [`company:${f.key}`, await countForBuiltin("COMPANY", f, activeTenantId)] as const
      ),
    ]);
    setBuiltinCounts(Object.fromEntries(builtinEntries));
  }, [activeTenantId]);

  useEffect(() => {
    loadAll();
    const handleChanged = () => {
      void loadAll();
    };
    window.addEventListener("crm:segments-changed", handleChanged);
    return () => window.removeEventListener("crm:segments-changed", handleChanged);
  }, [loadAll]);

  const isActive = (href: string) => {
    const [hrefPath, hrefQuery] = href.split("?");
    if (pathname !== hrefPath) return false;
    if (!hrefQuery) return !activeBuiltin && !activeSegmentId;
    const params = new URLSearchParams(hrefQuery);
    return params.get("builtin") === activeBuiltin && params.get("segmentId") === activeSegmentId;
  };

  const peopleRows: NavRow[] = [
    ...PEOPLE_BUILTIN_FILTERS.filter((f) => !hiddenPeopleKeys.includes(f.key)).map((f) => ({
      key: f.key,
      label: f.label,
      href: peopleHref({ builtin: f.key }),
      count: builtinCounts[`people:${f.key}`] ?? null,
    })),
    ...peopleSegments.map((s) => ({
      key: s.id,
      label: s.name,
      href: peopleHref({ segmentId: s.id }),
      count: segmentCounts[s.id] ?? null,
    })),
  ];

  const companyRows: NavRow[] = [
    ...COMPANY_BUILTIN_FILTERS.filter((f) => !hiddenCompanyKeys.includes(f.key)).map((f) => ({
      key: f.key,
      label: f.label,
      href: companiesHref({ builtin: f.key }),
      count: builtinCounts[`company:${f.key}`] ?? null,
    })),
    ...companySegments.map((s) => ({
      key: s.id,
      label: s.name,
      href: companiesHref({ segmentId: s.id }),
      count: segmentCounts[s.id] ?? null,
    })),
  ];

  return (
    <div className="w-60 shrink-0 overflow-y-auto border-r border-white/5 bg-[#0c0d11] p-3">
      <NavGroup
        title="People"
        icon={
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
            <path
              strokeLinecap="round"
              strokeLinejoin="round"
              d="M17 21v-2a4 4 0 0 0-3-3.87M9 21v-2a4 4 0 0 0-3-3.87M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"
            />
          </svg>
        }
        expanded={peopleExpanded}
        onToggleExpand={() => setPeopleExpanded((v) => !v)}
        rootHref="/dashboard/contacts"
        rows={peopleRows}
        isActive={isActive}
        onOpenCreatePopover
        createPopoverContent={
          <QuickPickerContent
            builtinFilters={PEOPLE_BUILTIN_FILTERS}
            segments={peopleSegments}
            hrefFor={peopleHref}
            manageHref="/dashboard/contacts/segments?entityType=CONTACT"
          />
        }
      />

      {enableCompanies && (
        <NavGroup
          title="Companies"
          icon={
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
              <path strokeLinecap="round" strokeLinejoin="round" d="M3 21h18M5 21V7l7-4 7 4v14M9 9h1m-1 4h1m4-4h1m-1 4h1m-5 8v-4h4v4" />
            </svg>
          }
          expanded={companiesExpanded}
          onToggleExpand={() => setCompaniesExpanded((v) => !v)}
          rootHref="/dashboard/companies"
          rows={companyRows}
          isActive={isActive}
          onOpenCreatePopover
          createPopoverContent={
            <QuickPickerContent
              builtinFilters={COMPANY_BUILTIN_FILTERS}
              segments={companySegments}
              hrefFor={companiesHref}
              manageHref="/dashboard/contacts/segments?entityType=COMPANY"
            />
          }
        />
      )}

      <div className="mb-2">
        <Link
          href="/dashboard/contacts/conversations"
          className={`flex items-center gap-2 rounded-lg px-1 py-1.5 text-xs font-bold uppercase tracking-wider transition ${
            pathname === "/dashboard/contacts/conversations"
              ? "text-orange-300"
              : "text-slate-300 hover:text-white"
          }`}
        >
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
            <path
              strokeLinecap="round"
              strokeLinejoin="round"
              d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"
            />
          </svg>
          Conversations
        </Link>
      </div>

      <div className="mb-2">
        <Link
          href="/dashboard/contacts/segments"
          className={`flex items-center gap-2 rounded-lg px-1 py-1.5 text-xs font-bold uppercase tracking-wider transition ${
            pathname === "/dashboard/contacts/segments"
              ? "text-orange-300"
              : "text-slate-300 hover:text-white"
          }`}
        >
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5">
            <path
              strokeLinecap="round"
              strokeLinejoin="round"
              d="M3 4h18l-7 8v6l-4 2v-8L3 4z"
            />
          </svg>
          Segments
        </Link>
      </div>
    </div>
  );
}
