"use client";

import { useState } from "react";
import Link from "next/link";
import {
  ArrowRight,
  BarChart2,
  BookOpen,
  Bot,
  Check,
  ChevronDown,
  ChevronRight,
  Globe,
  Inbox,
  Mail,
  MessageSquare,
  Send,
  Settings,
  Users,
} from "lucide-react";

import { Avatar } from "@/components/ui/avatar";
import { formatRelativeTime } from "@/features/dashboard/inbox/utils/inbox-helpers";
import type { ConversationListItem } from "@/services/conversation.service";
import type { ChannelType } from "@/services/channel.service";
import { useSetupChecklist, type SetupStep } from "./use-setup-checklist";
import {
  useDashboardOverview,
  type DashboardInboxSnapshot,
  type DashboardOverviewSnapshot,
} from "./use-dashboard-overview";

const CHANNEL_DISPLAY: Array<{
  type: ChannelType;
  label: string;
  helper: string;
  icon: typeof Globe;
}> = [
  {
    type: "WEB_WIDGET",
    label: "Web Chat",
    helper: "Website widget",
    icon: Globe,
  },
  {
    type: "EMAIL",
    label: "Email",
    helper: "Support mailbox",
    icon: Mail,
  },
  {
    type: "FB_MESSENGER",
    label: "Messenger",
    helper: "Facebook Page",
    icon: MessageSquare,
  },
  {
    type: "TELEGRAM",
    label: "Telegram",
    helper: "Support bot",
    icon: Send,
  },
  {
    type: "ZALO_BOT",
    label: "Zalo Bot",
    helper: "Zalo chatbot",
    icon: Bot,
  },
];

function channelLabel(channelType?: string): string {
  switch ((channelType || "").toUpperCase()) {
    case "EMAIL":
      return "Email";
    case "FB_MESSENGER":
      return "Messenger";
    case "TELEGRAM":
      return "Telegram";
    case "ZALO_BOT":
      return "Zalo Bot";
    default:
      return "Web Chat";
  }
}

function conversationStatusText(status?: string): { label: string; dotClass: string } {
  switch ((status || "").toUpperCase()) {
    case "PENDING_AGENT":
      return { label: "Waiting for reply", dotClass: "bg-amber-400" };
    case "BOT_HANDLED":
      return { label: "With Fin AI", dotClass: "bg-slate-400" };
    case "AGENT_HANDLED":
      return { label: "In conversation", dotClass: "bg-sky-400" };
    default:
      return { label: "Open", dotClass: "bg-slate-400" };
  }
}

function DashboardSkeleton() {
  return (
    <div className="space-y-5">
      <div className="h-12 animate-pulse rounded-xl border border-white/[0.06] bg-[#12151C]" />
      <div className="grid gap-5 xl:grid-cols-[1.25fr_0.85fr]">
        <div className="h-[360px] animate-pulse rounded-2xl border border-white/[0.06] bg-[#12151C]" />
        <div className="h-[360px] animate-pulse rounded-2xl border border-white/[0.06] bg-[#12151C]" />
      </div>
    </div>
  );
}

function ConversationRow({ conv }: { conv: ConversationListItem }) {
  const customerName = conv.contactName?.trim() || "Customer";
  const snippet = conv.lastMessageContent?.trim() || "Started a new conversation";
  const timeText = formatRelativeTime(conv.lastMessageSentAt || conv.updatedAt || conv.createdAt);
  const status = conversationStatusText(conv.status);
  const unread = conv.unreadCount ?? 0;

  return (
    <Link
      href={`/dashboard/inbox?conversationId=${encodeURIComponent(conv.id)}`}
      className="group flex items-start justify-between gap-4 rounded-xl border border-white/[0.06] bg-[#161922] px-4 py-3.5 transition hover:border-white/15 hover:bg-[#1B1F2A]"
    >
      <div className="flex min-w-0 items-start gap-3">
        <Avatar
          src={conv.contactAvatarUrl}
          name={customerName}
          seed={conv.contactId || conv.id}
          size={36}
        />
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <span className="truncate text-sm font-medium text-white">{customerName}</span>
            <span className="text-xs text-slate-400">&middot; {channelLabel(conv.channelType)}</span>
            {unread > 0 && (
              <span className="inline-flex h-4.5 min-w-4.5 items-center justify-center rounded-full bg-white/15 px-1.5 text-[11px] font-medium text-white">
                {unread}
              </span>
            )}
          </div>
          <p className="mt-1 truncate text-xs text-slate-400">{snippet}</p>
        </div>
      </div>

      <div className="flex shrink-0 flex-col items-end gap-1.5 text-right">
        {timeText && <span className="text-[11px] text-slate-500">{timeText}</span>}
        <span className="inline-flex items-center gap-1.5 text-[11px] text-slate-300">
          <span className={`h-1.5 w-1.5 rounded-full ${status.dotClass}`} aria-hidden="true" />
          {status.label}
        </span>
      </div>
    </Link>
  );
}

function CustomerQueuePanel({
  inbox,
  canAccessInbox,
}: {
  inbox: DashboardInboxSnapshot;
  canAccessInbox: boolean;
}) {
  const hasWaitingOption = inbox.canViewQueue;
  const hasAssignedOption = inbox.canViewAssigned;

  const [tab, setTab] = useState<"waiting" | "mine">(
    hasWaitingOption ? "waiting" : "mine",
  );

  const effectiveTab =
    tab === "waiting" && hasWaitingOption
      ? "waiting"
      : hasAssignedOption
        ? "mine"
        : "active";

  const conversations =
    effectiveTab === "waiting"
      ? inbox.waitingList
      : effectiveTab === "mine"
        ? inbox.assignedList
        : inbox.activeList;

  return (
    <section className="rounded-2xl border border-white/[0.07] bg-[#12151C] p-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold text-white">Customer conversations</h2>
          <p className="mt-0.5 text-xs text-slate-400">
            Select a conversation to reply in Inbox
          </p>
        </div>

        <div className="flex items-center gap-1 rounded-xl border border-white/[0.07] bg-[#0B0D12] p-1 text-xs">
          {hasWaitingOption && (
            <button
              type="button"
              onClick={() => setTab("waiting")}
              className={[
                "cursor-pointer rounded-lg px-3 py-1.5 font-medium tabular-nums transition",
                effectiveTab === "waiting"
                  ? "bg-white/10 text-white"
                  : "text-slate-400 hover:text-slate-200",
              ].join(" ")}
            >
              Waiting ({inbox.unassigned})
            </button>
          )}
          {hasAssignedOption && (
            <button
              type="button"
              onClick={() => setTab("mine")}
              className={[
                "cursor-pointer rounded-lg px-3 py-1.5 font-medium tabular-nums transition",
                effectiveTab === "mine"
                  ? "bg-white/10 text-white"
                  : "text-slate-400 hover:text-slate-200",
              ].join(" ")}
            >
              Assigned to you ({inbox.assignedToMe})
            </button>
          )}
        </div>
      </div>

      <div className="mt-5 space-y-2.5">
        {conversations.length > 0 ? (
          conversations.map((conv) => <ConversationRow key={conv.id} conv={conv} />)
        ) : (
          <div className="flex flex-col items-center justify-center rounded-xl border border-dashed border-white/10 bg-[#0B0D12]/40 px-6 py-12 text-center">
            <Inbox className="h-6 w-6 text-slate-500" aria-hidden="true" />
            <p className="mt-3 text-sm font-medium text-white">
              {effectiveTab === "waiting"
                ? "No customers waiting right now"
                : "No open conversations assigned to you"}
            </p>
            <p className="mt-1 max-w-sm text-xs leading-5 text-slate-400">
              New messages from your connected support channels will appear here automatically.
            </p>
            {canAccessInbox && (
              <Link
                href="/dashboard/inbox"
                className="mt-4 inline-flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/[0.05] px-3.5 py-2 text-xs font-medium text-slate-200 transition hover:bg-white/10"
              >
                <span>Open inbox</span>
                <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
              </Link>
            )}
          </div>
        )}
      </div>

      {conversations.length > 0 && canAccessInbox && (
        <div className="mt-4 flex items-center justify-between border-t border-white/[0.06] pt-4 text-xs">
          <span className="text-slate-500">
            Showing {conversations.length} recent conversations
          </span>
          <Link
            href="/dashboard/inbox"
            className="inline-flex items-center gap-1 font-medium text-slate-200 hover:text-white hover:underline"
          >
            <span>Open full inbox</span>
            <ChevronRight className="h-3.5 w-3.5" aria-hidden="true" />
          </Link>
        </div>
      )}
    </section>
  );
}

function StepDot({ completed, isCurrent }: { completed: boolean; isCurrent?: boolean }) {
  if (completed) {
    return (
      <span className="flex h-4 w-4 shrink-0 items-center justify-center rounded-full bg-white/12 text-slate-200">
        <Check className="h-2.5 w-2.5" strokeWidth={2.5} aria-hidden="true" />
      </span>
    );
  }
  return (
    <span
      className={[
        "h-4 w-4 shrink-0 rounded-full border",
        isCurrent ? "border-white bg-white/15" : "border-slate-600",
      ].join(" ")}
    />
  );
}

function OnboardingBanner({
  steps,
  completedCount,
  total,
}: {
  steps: SetupStep[];
  completedCount: number;
  total: number;
}) {
  const [expanded, setExpanded] = useState(false);

  return (
    <section className="rounded-xl border border-white/[0.07] bg-[#12151C] px-4 py-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5 text-xs text-slate-300">
          <span className="h-2 w-2 rounded-full bg-emerald-400" aria-hidden="true" />
          <span className="font-medium text-white">
            Setup complete ({completedCount}/{total})
          </span>
          <span className="hidden text-slate-400 sm:inline">
            &mdash; Channels, teammates, brand, knowledge, and Fin AI are ready.
          </span>
        </div>

        <button
          type="button"
          onClick={() => setExpanded((prev) => !prev)}
          className="inline-flex cursor-pointer items-center gap-1 rounded-lg px-2.5 py-1 text-xs font-medium text-slate-300 transition hover:bg-white/[0.06] hover:text-white"
        >
          <span>{expanded ? "Hide" : "Review setup"}</span>
          <ChevronDown
            className={`h-3.5 w-3.5 transition-transform ${expanded ? "rotate-180" : ""}`}
            aria-hidden="true"
          />
        </button>
      </div>

      {expanded && (
        <div className="mt-3 grid gap-2 border-t border-white/[0.06] pt-3 sm:grid-cols-2 lg:grid-cols-5">
          {steps.map((step) => (
            <Link
              key={step.id}
              href={step.href}
              className="flex items-center justify-between gap-2 rounded-lg border border-white/[0.06] bg-[#161922] px-3 py-2 text-xs text-slate-200 transition hover:border-white/15 hover:text-white"
            >
              <span className="flex min-w-0 items-center gap-2">
                <StepDot completed={step.completed} />
                <span className="truncate">{step.title}</span>
              </span>
              <ChevronRight className="h-3.5 w-3.5 shrink-0 text-slate-500" aria-hidden="true" />
            </Link>
          ))}
        </div>
      )}
    </section>
  );
}

function OnboardingChecklistCard({
  steps,
  completedCount,
  total,
}: {
  steps: SetupStep[];
  completedCount: number;
  total: number;
}) {
  const current = steps.find((step) => !step.completed) ?? null;
  const progressPct = total > 0 ? Math.round((completedCount / total) * 100) : 0;

  return (
    <section className="rounded-2xl border border-white/[0.07] bg-[#12151C] p-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold text-white">Finish setting up your support desk</h2>
          <p className="mt-0.5 text-xs text-slate-400">
            {completedCount} of {total} essentials completed
          </p>
        </div>
        <span className="text-xs font-medium tabular-nums text-slate-300">
          {progressPct}%
        </span>
      </div>

      <div className="mt-3 h-1.5 w-full overflow-hidden rounded-full bg-white/[0.08]">
        <div
          className="h-full rounded-full bg-white transition-all duration-300"
          style={{ width: `${progressPct}%` }}
        />
      </div>

      {current && (
        <div className="mt-5 flex flex-col justify-between gap-4 rounded-xl border border-white/10 bg-[#161922] p-5 sm:flex-row sm:items-center">
          <div>
            <span className="text-xs font-medium text-slate-400">Next step</span>
            <h3 className="mt-1 text-base font-semibold text-white">{current.title}</h3>
            <p className="mt-1 text-xs leading-5 text-slate-300">{current.description}</p>
          </div>
          <Link
            href={current.href}
            className="inline-flex shrink-0 items-center gap-2 rounded-xl bg-white px-4 py-2.5 text-xs font-semibold text-slate-950 shadow-xs transition hover:bg-slate-100"
          >
            <span>{current.title}</span>
            <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
          </Link>
        </div>
      )}

      <div className="mt-4 divide-y divide-white/[0.06] overflow-hidden rounded-xl border border-white/[0.06] bg-[#0B0D12]/40">
        {steps.map((step) => {
          const isCurrent = current?.id === step.id;
          return (
            <Link
              key={step.id}
              href={step.href}
              className="flex items-center justify-between gap-4 px-4 py-3.5 transition hover:bg-white/[0.04]"
            >
              <div className="flex min-w-0 items-center gap-3">
                <StepDot completed={step.completed} isCurrent={isCurrent} />
                <div className="min-w-0">
                  <p className="text-sm font-medium text-white">{step.title}</p>
                  <p className="mt-0.5 truncate text-xs text-slate-400">{step.description}</p>
                </div>
              </div>
              <div className="flex shrink-0 items-center gap-2">
                <span className="text-xs text-slate-400">
                  {step.completed ? "Ready" : "To do"}
                </span>
                <ChevronRight className="h-4 w-4 text-slate-500" aria-hidden="true" />
              </div>
            </Link>
          );
        })}
      </div>
    </section>
  );
}

function SupportReadinessAside({
  inbox,
  channels,
  finAi,
  knowledge,
  reports,
  canAccessSettings,
  canAccessReports,
  canAccessAiAgent,
  canAccessKnowledge,
}: {
  inbox: DashboardOverviewSnapshot["inbox"];
  channels: DashboardOverviewSnapshot["channels"];
  finAi: DashboardOverviewSnapshot["finAi"];
  knowledge: DashboardOverviewSnapshot["knowledge"];
  reports: DashboardOverviewSnapshot["reports"];
  canAccessSettings: boolean;
  canAccessReports: boolean;
  canAccessAiAgent: boolean;
  canAccessKnowledge: boolean;
}) {
  return (
    <aside className="space-y-4">
      {/* Support Channels */}
      <div className="rounded-2xl border border-white/[0.07] bg-[#12151C] p-6">
        <div className="flex items-center justify-between gap-2">
          <div>
            <h2 className="text-base font-semibold text-white">Support channels</h2>
            <p className="mt-0.5 text-xs text-slate-400">
              {channels
                ? `${channels.active} active connection${channels.active === 1 ? "" : "s"} across your channels`
                : "Where customers can message your team"}
            </p>
          </div>
          {canAccessSettings && (
            <Link
              href="/dashboard/settings?tab=web-widget"
              className="text-xs font-medium text-slate-300 hover:text-white hover:underline"
            >
              Manage
            </Link>
          )}
        </div>

        {channels ? (
          <div className="mt-4 divide-y divide-white/[0.06] overflow-hidden rounded-xl border border-white/[0.06] bg-[#161922]/70">
            {CHANNEL_DISPLAY.map((ch) => {
              const Icon = ch.icon;
              const active = channels.activeTypes.includes(ch.type);
              return (
                <div
                  key={ch.type}
                  className="flex items-center justify-between px-3.5 py-2.5"
                >
                  <div className="flex items-center gap-3">
                    <Icon className="h-4 w-4 text-slate-400" aria-hidden="true" />
                    <div>
                      <p className="text-xs font-medium text-white">{ch.label}</p>
                      <p className="text-[11px] text-slate-500">{ch.helper}</p>
                    </div>
                  </div>
                  <span className="inline-flex items-center gap-1.5 text-xs text-slate-300">
                    <span
                      className={`h-1.5 w-1.5 rounded-full ${
                        active ? "bg-emerald-400" : "bg-slate-600"
                      }`}
                      aria-hidden="true"
                    />
                    <span className={active ? "text-slate-200" : "text-slate-500"}>
                      {active ? "Active" : "Not set up"}
                    </span>
                  </span>
                </div>
              );
            })}
          </div>
        ) : inbox && inbox.canViewAssigned ? (
          <div className="mt-4 divide-y divide-white/[0.06] overflow-hidden rounded-xl border border-white/[0.06] bg-[#161922]/70">
            {[
              { label: "Web Chat", value: inbox.channels.webWidget, icon: Globe },
              { label: "Email", value: inbox.channels.email, icon: Mail },
              { label: "Messenger & Telegram", value: inbox.channels.social, icon: MessageSquare },
            ].map((item) => {
              const Icon = item.icon;
              return (
                <div key={item.label} className="flex items-center justify-between px-3.5 py-2.5 text-xs">
                  <span className="flex items-center gap-2.5 text-slate-200">
                    <Icon className="h-4 w-4 text-slate-400" aria-hidden="true" />
                    {item.label}
                  </span>
                  <span className="font-medium tabular-nums text-white">{item.value}</span>
                </div>
              );
            })}
          </div>
        ) : (
          <p className="mt-4 text-xs leading-5 text-slate-400">
            Conversations from Web Chat, Email, Facebook Messenger, and Telegram arrive in your team inbox.
          </p>
        )}
      </div>

      {/* Help Center, Fin AI & Weekly Activity */}
      {(finAi || knowledge || reports) && (
        <div className="rounded-2xl border border-white/[0.07] bg-[#12151C] p-6 space-y-4">
          <h2 className="text-base font-semibold text-white">Team &amp; AI overview</h2>

          <div className="divide-y divide-white/[0.06] overflow-hidden rounded-xl border border-white/[0.06] bg-[#161922]/70">
            {finAi && (
              <Link
                href={canAccessAiAgent ? "/dashboard/ai-agent" : "/dashboard"}
                className="flex items-center justify-between px-3.5 py-3 transition hover:bg-white/[0.03]"
              >
                <div className="flex items-center gap-3">
                  <Bot className="h-4 w-4 text-slate-400" aria-hidden="true" />
                  <div>
                    <p className="text-xs font-medium text-white">Fin AI Assistant</p>
                    <p className="text-[11px] text-slate-400">
                      {finAi.enabled
                        ? "Helping reply to common questions"
                        : "Currently paused"}
                    </p>
                  </div>
                </div>
                <span className="inline-flex items-center gap-1.5 text-xs text-slate-200">
                  <span
                    className={`h-1.5 w-1.5 rounded-full ${
                      finAi.enabled ? "bg-emerald-400" : "bg-slate-600"
                    }`}
                    aria-hidden="true"
                  />
                  {finAi.enabled ? "Active" : "Paused"}
                </span>
              </Link>
            )}

            {knowledge && (
              <Link
                href={canAccessKnowledge ? "/dashboard/knowledge" : "/dashboard"}
                className="flex items-center justify-between px-3.5 py-3 transition hover:bg-white/[0.03]"
              >
                <div className="flex items-center gap-3">
                  <BookOpen className="h-4 w-4 text-slate-400" aria-hidden="true" />
                  <div>
                    <p className="text-xs font-medium text-white">Help Center &amp; Guides</p>
                    <p className="text-[11px] text-slate-400">
                      {knowledge.helpcenterCount} public guides &middot; {knowledge.finCount} for Fin
                    </p>
                  </div>
                </div>
                <span className="text-xs font-medium tabular-nums text-slate-200">
                  {knowledge.totalActive} total
                </span>
              </Link>
            )}

            {reports && (
              <Link
                href={canAccessReports ? "/dashboard/reports" : "/dashboard"}
                className="flex items-center justify-between px-3.5 py-3 transition hover:bg-white/[0.03]"
              >
                <div className="flex items-center gap-3">
                  <BarChart2 className="h-4 w-4 text-slate-400" aria-hidden="true" />
                  <div>
                    <p className="text-xs font-medium text-white">Last 7 days</p>
                    <p className="text-[11px] text-slate-400">
                      {reports.newConversations7d} new customer threads
                    </p>
                  </div>
                </div>
                <span className="text-xs font-medium tabular-nums text-slate-200">
                  {reports.resolvedConversations7d} resolved
                </span>
              </Link>
            )}
          </div>
        </div>
      )}
    </aside>
  );
}

export function DashboardHome() {
  const setup = useSetupChecklist();
  const overview = useDashboardOverview();

  const shortcutCards = [
    {
      enabled: overview.routeAccess.inbox,
      href: "/dashboard/inbox",
      title: "Team Inbox",
      desc: "Reply to live customer chats and emails.",
      icon: Inbox,
    },
    {
      enabled: overview.routeAccess.aiAgent,
      href: "/dashboard/ai-agent",
      title: "Fin AI Assistant",
      desc: "Set tone, handoff rules, and review replies.",
      icon: Bot,
    },
    {
      enabled: overview.routeAccess.knowledge,
      href: "/dashboard/knowledge",
      title: "Knowledge & Guides",
      desc: "Write Help Center articles and manage sources.",
      icon: BookOpen,
    },
    {
      enabled: overview.routeAccess.contacts,
      href: "/dashboard/contacts",
      title: "Customers",
      desc: "Browse customer profiles and past history.",
      icon: Users,
    },
    {
      enabled: overview.routeAccess.reports,
      href: "/dashboard/reports",
      title: "Support Reports",
      desc: "Review volume and team response times.",
      icon: BarChart2,
    },
    {
      enabled: overview.routeAccess.outbound,
      href: "/dashboard/outbound",
      title: "Campaigns",
      desc: "Send customer announcements by Email or Telegram.",
      icon: Send,
    },
    {
      enabled: overview.routeAccess.settings,
      href: "/dashboard/settings",
      title: "Settings",
      desc: "Configure channels, team members, and branding.",
      icon: Settings,
    },
  ].filter((item) => item.enabled);

  const showInitialSkeleton = (setup.visible && !setup.ready) || overview.loading;

  const summaryBits: string[] = [];
  if (overview.inbox) {
    if (overview.inbox.canViewQueue) {
      summaryBits.push(
        `${overview.inbox.unassigned} waiting for reply`,
      );
    }
    if (overview.inbox.canViewAssigned) {
      summaryBits.push(`${overview.inbox.assignedToMe} assigned to you`);
    } else if (overview.inbox.canViewManagement) {
      summaryBits.push(`${overview.inbox.allConversations} open conversations`);
    }
  }

  return (
    <div className="h-full overflow-auto p-6 lg:p-8">
      <div className="mx-auto max-w-6xl space-y-6">
        {/* Clean Customer Support Header */}
        <header className="flex flex-col justify-between gap-4 border-b border-white/[0.07] pb-5 sm:flex-row sm:items-center">
          <div>
            <div className="flex flex-wrap items-center gap-2 text-xs text-slate-400">
              <span>{overview.workspaceName || "Support Desk"}</span>
              {overview.planName && (
                <>
                  <span>&middot;</span>
                  <span>
                    {overview.planName}
                    {overview.subscriptionStatus === "TRIAL" ? " Trial" : ""}
                  </span>
                </>
              )}
            </div>
            <h1 className="mt-1.5 text-2xl font-semibold tracking-tight text-white sm:text-[28px]">
              {overview.firstName ? `Welcome back, ${overview.firstName}` : "Support desk"}
            </h1>
            <p className="mt-1 text-sm text-slate-400">
              {summaryBits.length > 0
                ? summaryBits.join(" · ")
                : "Here is today's overview of your customer support workspace."}
            </p>
          </div>

          {overview.routeAccess.inbox && (
            <Link
              href="/dashboard/inbox"
              className="inline-flex shrink-0 items-center gap-2 self-start rounded-xl bg-white px-4 py-2.5 text-xs font-semibold text-slate-950 shadow-xs transition hover:bg-slate-100 sm:self-auto"
            >
              <span>Open Inbox</span>
              <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
            </Link>
          )}
        </header>

        {showInitialSkeleton ? (
          <DashboardSkeleton />
        ) : (
          <>
            {setup.visible && setup.allDone && (
              <OnboardingBanner
                steps={setup.steps}
                completedCount={setup.completedCount}
                total={setup.total}
              />
            )}

            <div className="grid gap-5 xl:grid-cols-[1.25fr_0.85fr]">
              {setup.visible && !setup.allDone ? (
                <OnboardingChecklistCard
                  steps={setup.steps}
                  completedCount={setup.completedCount}
                  total={setup.total}
                />
              ) : overview.inbox ? (
                <CustomerQueuePanel
                  inbox={overview.inbox}
                  canAccessInbox={overview.routeAccess.inbox}
                />
              ) : (
                <section className="rounded-2xl border border-white/[0.07] bg-[#12151C] p-6">
                  <h2 className="text-base font-semibold text-white">Customer support workspace</h2>
                  <p className="mt-1.5 text-sm leading-6 text-slate-400">
                    Use the tools below or the left menu to access the support sections enabled for your account.
                  </p>
                </section>
              )}

              <SupportReadinessAside
                inbox={overview.inbox}
                channels={overview.channels}
                finAi={overview.finAi}
                knowledge={overview.knowledge}
                reports={overview.reports}
                canAccessSettings={overview.routeAccess.settings}
                canAccessReports={overview.routeAccess.reports}
                canAccessAiAgent={overview.routeAccess.aiAgent}
                canAccessKnowledge={overview.routeAccess.knowledge}
              />
            </div>

            {shortcutCards.length > 0 && (
              <section aria-label="Workspace tools" className="pt-1">
                <h2 className="mb-3 text-xs font-medium text-slate-400">Workspace tools</h2>
                <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
                  {shortcutCards.map((card) => {
                    const Icon = card.icon;
                    return (
                      <Link
                        key={card.href}
                        href={card.href}
                        className="flex items-start gap-3 rounded-xl border border-white/[0.07] bg-[#12151C] p-4 transition hover:border-white/15 hover:bg-[#161922]"
                      >
                        <Icon className="mt-0.5 h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
                        <div className="min-w-0">
                          <p className="text-sm font-medium text-white">{card.title}</p>
                          <p className="mt-0.5 text-xs leading-5 text-slate-400">{card.desc}</p>
                        </div>
                      </Link>
                    );
                  })}
                </div>
              </section>
            )}
          </>
        )}
      </div>
    </div>
  );
}
