"use client";

import Link from "next/link";
import { RightOutlined } from "@ant-design/icons";

export interface Crumb {
  label: string;
  href?: string;
}

export function HelpCenterBreadcrumb({ tenantId, trail }: { tenantId: string; trail: Crumb[] }) {
  const crumbs: Crumb[] = [{ label: "All Collections", href: `/help/${tenantId}` }, ...trail];

  return (
    <nav aria-label="Breadcrumb" className="flex flex-wrap items-center gap-2 text-sm">
      {crumbs.map((crumb, index) => {
        const isLast = index === crumbs.length - 1;
        return (
          <span key={`${crumb.label}-${index}`} className="flex min-w-0 items-center gap-2">
            {index > 0 && <RightOutlined className="text-[10px] text-slate-400!" />}
            {crumb.href && !isLast ? (
              <Link href={crumb.href} className="text-slate-600 transition hover:text-slate-950">
                {crumb.label}
              </Link>
            ) : (
              <span className="max-w-[22rem] truncate text-slate-400">{crumb.label}</span>
            )}
          </span>
        );
      })}
    </nav>
  );
}
