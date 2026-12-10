"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { Button, ColorPicker, Empty, Input, Skeleton, Tooltip } from "antd";
import { CopyOutlined, ExportOutlined, RightOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { storageService } from "@/services/storage.service";
import { DEFAULT_HELP_CENTER_COLOR, HELP_CENTER_COLOR_PRESETS } from "@/features/help-center/help-center-brand";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { useTeammateNames } from "./hooks/use-teammate-names";
import {
  helpCenterSettingsService,
  type HelpCenterSettingsResponse,
} from "@/services/help-center-settings.service";
import {
  knowledgeContentService,
  type ContentSummaryResponse,
} from "@/services/knowledge-content.service";
import {
  knowledgePublicService,
  type HelpCenterCategory,
} from "@/services/knowledge-public.service";

const LIVE_ARTICLES_LIMIT = 50;

export function HelpCenterSettingsPage() {
  const timezone = useWorkspaceTimezone();
  const router = useRouter();
  const tenantId = useActiveWorkspace();
  const { folders } = useKnowledgeFolders();
  const { resolve } = useTeammateNames();

  const [settings, setSettings] = useState<HelpCenterSettingsResponse | null>(
    null,
  );
  const [siteName, setSiteName] = useState("");
  const [tagline, setTagline] = useState("");
  const [logoUrl, setLogoUrl] = useState("");
  const [logoFile, setLogoFile] = useState<File | null>(null);
  const [primaryColor, setPrimaryColor] = useState(DEFAULT_HELP_CENTER_COLOR);
  const [isLoading, setIsLoading] = useState(true);
  const [isSaving, setIsSaving] = useState(false);

  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(
    null,
  );
  const [liveArticles, setLiveArticles] = useState<
    ContentSummaryResponse[] | null
  >(null);
  const [liveTotal, setLiveTotal] = useState(0);

  const applySettings = useCallback((result: HelpCenterSettingsResponse) => {
    setSettings(result);
    setSiteName(result.siteName);
    setTagline(result.tagline ?? "");
    setLogoUrl(result.logoUrl ?? "");
    setLogoFile(null);
    setPrimaryColor(result.primaryColor ?? DEFAULT_HELP_CENTER_COLOR);
  }, []);

  // Local preview of a logo picked but not uploaded yet.
  const logoPreview = useMemo(
    () => (logoFile ? URL.createObjectURL(logoFile) : null),
    [logoFile],
  );
  useEffect(
    () => () => {
      if (logoPreview) URL.revokeObjectURL(logoPreview);
    },
    [logoPreview],
  );

  const loadSettings = useCallback(async () => {
    setIsLoading(true);
    try {
      const result = await helpCenterSettingsService.getSettings();
      applySettings(result);
    } catch (err) {
      toast.error(
        err instanceof ApiError
          ? err.message
          : "Failed to load Help Center settings",
      );
    } finally {
      setIsLoading(false);
    }
  }, [applySettings]);

  useEffect(() => {
    loadSettings();
  }, [loadSettings]);

  useEffect(() => {
    if (!tenantId) return;
    knowledgePublicService
      .listCategories(tenantId)
      .then(setCategories)
      .catch(() => setCategories([]));
  }, [tenantId]);

  useEffect(() => {
    knowledgeContentService
      .searchContent({
        type: "PUBLIC_ARTICLE",
        status: "PUBLISHED",
        helpcenterEnabled: true,
        page: 0,
        size: LIVE_ARTICLES_LIMIT,
      })
      .then((result) => {
        setLiveArticles(result.items);
        setLiveTotal(result.totalElements);
      })
      .catch(() => setLiveArticles([]));
  }, []);

  const folderNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const folder of folders) map.set(folder.id, folder.name);
    return map;
  }, [folders]);

  const hasChanges =
    settings !== null &&
    (siteName !== settings.siteName ||
      tagline !== (settings.tagline ?? "") ||
      logoFile !== null ||
      logoUrl !== (settings.logoUrl ?? "") ||
      primaryColor !== (settings.primaryColor ?? DEFAULT_HELP_CENTER_COLOR));

  const handleSave = async () => {
    if (!siteName.trim()) {
      toast.error("Site name is required");
      return;
    }

    setIsSaving(true);
    try {
      const uploadedLogo = logoFile
        ? await storageService.uploadImageAsset(logoFile, "brand")
        : null;
      const updated = await helpCenterSettingsService.updateSettings({
        siteName: siteName.trim(),
        tagline,
        logoUrl: uploadedLogo ?? logoUrl,
        primaryColor,
      });
      applySettings(updated);
      toast.success("Help Center settings saved");
    } catch (err) {
      toast.error(
        err instanceof ApiError || err instanceof Error
          ? err.message
          : "Failed to save Help Center settings",
      );
    } finally {
      setIsSaving(false);
    }
  };

  const [origin, setOrigin] = useState("");
  useEffect(() => {
    setOrigin(window.location.origin);
  }, []);

  const publicUrl = tenantId && origin ? `${origin}/help/${tenantId}` : "";

  const handleCopyLink = async () => {
    if (!publicUrl) return;
    await navigator.clipboard.writeText(publicUrl);
    toast.success("Link copied");
  };

  return (
    <div className="flex min-w-0 flex-1 flex-col overflow-hidden">
      <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <svg
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth={2}
              strokeLinecap="round"
              strokeLinejoin="round"
              className="h-4 w-4 text-white"
            >
              <circle cx="12" cy="12" r="10" />
              <path d="M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3" />
              <line x1="12" y1="17" x2="12.01" y2="17" />
            </svg>
          </span>
          <h1 className="text-lg font-bold tracking-tight text-white">
            Help Center
          </h1>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            disabled={!publicUrl}
            onClick={handleCopyLink}
            className="flex cursor-pointer items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-medium text-slate-200 transition hover:bg-white/10 hover:text-white disabled:cursor-not-allowed disabled:opacity-50"
          >
            <CopyOutlined className="text-xs" />
            <span>Copy link</span>
          </button>
          <button
            type="button"
            disabled={!publicUrl}
            onClick={() =>
              window.open(publicUrl, "_blank", "noopener,noreferrer")
            }
            className="flex cursor-pointer items-center gap-1.5 rounded-xl bg-orange-600 px-4 py-2 text-xs font-semibold text-white shadow transition hover:bg-orange-500 disabled:cursor-not-allowed disabled:opacity-50"
          >
            <ExportOutlined className="text-xs" />
            <span>View public page</span>
          </button>
        </div>
      </div>

      <div className="flex-1 overflow-y-auto p-6">
        <p className="mb-6 text-xs text-slate-500">
          Public URL: {publicUrl || "—"}
        </p>

        {isLoading ? (
          <Skeleton active paragraph={{ rows: 6 }} />
        ) : (
          <>
            <div className="mb-6 rounded-xl border border-white/10 bg-white/[0.02] p-5">
              <h2 className="mb-4 text-sm font-semibold text-white">
                Branding
              </h2>

              <div className="mb-4">
                <label className="mb-1 block text-xs font-medium text-slate-400">
                  Site name
                </label>
                <Input
                  value={siteName}
                  onChange={(e) => setSiteName(e.target.value)}
                  maxLength={80}
                />
                <p className="mt-1 text-xs text-slate-500">
                  Displayed in the Help Center header and footer.
                </p>
              </div>

              <div className="mb-4">
                <label className="mb-1 block text-xs font-medium text-slate-400">
                  Tagline
                </label>
                <Input
                  value={tagline}
                  onChange={(e) => setTagline(e.target.value)}
                  maxLength={160}
                />
                <p className="mt-1 text-xs text-slate-500">
                  Large headline shown on the Help Center home page, e.g.
                  &ldquo;Advice and answers from the Acme team&rdquo;.
                </p>
              </div>

              <div className="mb-4">
                <label
                  htmlFor="help-center-logo"
                  className="mb-1 block text-xs font-medium text-slate-400"
                >
                  Logo (optional)
                </label>
                <div className="flex items-center gap-4">
                  {(logoPreview || logoUrl) && (
                    <span className="flex h-12 w-12 shrink-0 items-center justify-center overflow-hidden rounded-lg border border-white/10 bg-white p-1">
                      {/* eslint-disable-next-line @next/next/no-img-element */}
                      <img
                        src={logoPreview ?? logoUrl}
                        alt="Help Center logo"
                        className="max-h-full max-w-full object-contain"
                      />
                    </span>
                  )}
                  <input
                    id="help-center-logo"
                    type="file"
                    accept="image/png,image/jpeg,image/webp,image/gif"
                    onChange={(e) => setLogoFile(e.target.files?.[0] ?? null)}
                    className="text-xs text-slate-400 file:mr-3 file:cursor-pointer file:rounded-lg file:border-0 file:bg-white/10 file:px-3 file:py-1.5 file:text-xs file:font-medium file:text-slate-200 hover:file:bg-white/15"
                  />
                  {(logoPreview || logoUrl) && (
                    <Button
                      size="small"
                      type="text"
                      onClick={() => {
                        setLogoFile(null);
                        setLogoUrl("");
                      }}
                    >
                      Remove logo
                    </Button>
                  )}
                </div>
                <p className="mt-1 text-xs text-slate-500">
                  Shown next to the site name. PNG, JPEG, WebP or GIF, up to 5
                  MB.
                </p>
              </div>

              <div className="mb-4">
                <span className="mb-1 block text-xs font-medium text-slate-400">
                  Brand color
                </span>
                <ColorPicker
                  value={primaryColor}
                  disabledAlpha
                  showText
                  presets={[
                    { label: "Suggested", colors: HELP_CENTER_COLOR_PRESETS },
                  ]}
                  onChangeComplete={(color) =>
                    setPrimaryColor(color.toHexString().toLowerCase())
                  }
                />
                <p className="mt-1 text-xs text-slate-500">
                  Background of the Help Center home page header. Text switches
                  between white and black to stay readable.
                </p>
              </div>

              <div className="flex items-center justify-between">
                <span className="text-xs text-slate-500">
                  {}
                  {settings?.updatedAt
                    ? `Last updated ${formatWorkspaceTimestamp(settings.updatedAt, timezone)}`
                    : null}
                </span>
                <Button
                  type="primary"
                  loading={isSaving}
                  disabled={!hasChanges}
                  onClick={handleSave}
                >
                  Save
                </Button>
              </div>
            </div>

            <div className="mb-6 rounded-xl border border-white/10 bg-white/[0.02] p-5">
              <h2 className="mb-1 text-sm font-semibold text-white">
                Categories
              </h2>
              <p className="mb-4 text-xs text-slate-500">
                Folders that have at least one published, Help Center-enabled
                article. To create or rename a category, use the folder tree in
                the sidebar.
              </p>

              {categories === null ? (
                <Skeleton active paragraph={{ rows: 3 }} title={false} />
              ) : categories.length === 0 ? (
                <Empty
                  description="No published articles have Help Center enabled yet"
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                />
              ) : (
                <ul className="-mx-2">
                  {categories.map((category) => (
                    <li key={category.folderId ?? "uncategorized"}>
                      {}
                      <Tooltip title="Open in Content" placement="left">
                        <button
                          type="button"
                          onClick={() =>
                            router.push(
                              category.folderId
                                ? `/dashboard/knowledge/contents?folderId=${category.folderId}`
                                : "/dashboard/knowledge/contents",
                            )
                          }
                          className="group flex w-full cursor-pointer items-center justify-between gap-3 rounded-lg px-2 py-2.5 text-left text-sm text-slate-200 transition hover:bg-white/5 hover:text-white focus:outline-none focus-visible:ring-2 focus-visible:ring-orange-400/60"
                        >
                          <span className="min-w-0 truncate">
                            {category.name}
                          </span>
                          <span className="flex shrink-0 items-center gap-2">
                            <span className="text-xs text-slate-500">
                              {category.articleCount}{" "}
                              {category.articleCount === 1
                                ? "article"
                                : "articles"}
                            </span>
                            <RightOutlined className="text-[10px] text-slate-500 opacity-0 transition group-hover:opacity-100 group-focus-visible:opacity-100" />
                          </span>
                        </button>
                      </Tooltip>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <div className="mb-6 rounded-xl border border-white/10 bg-white/[0.02] p-5">
              <h2 className="mb-1 text-sm font-semibold text-white">
                Live articles
              </h2>
              <p className="mb-4 text-xs text-slate-500">
                Articles currently visible on your public Help Center, along
                with who enabled them and when.
                {liveTotal > LIVE_ARTICLES_LIMIT
                  ? ` Showing the ${LIVE_ARTICLES_LIMIT} most recent of ${liveTotal} total.`
                  : ""}
              </p>

              {liveArticles === null ? (
                <Skeleton active paragraph={{ rows: 3 }} title={false} />
              ) : liveArticles.length === 0 ? (
                <Empty
                  description="No live articles yet"
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                />
              ) : (
                <ul className="divide-y divide-white/5">
                  {liveArticles.map((article) => (
                    <li
                      key={article.id}
                      className="flex items-center justify-between gap-4 py-2.5"
                    >
                      <div className="min-w-0">
                        <p className="truncate text-sm text-slate-200">
                          {article.title}
                        </p>
                        <p className="mt-0.5 text-xs text-slate-500">
                          {article.folderId
                            ? (folderNameById.get(article.folderId) ??
                              "Uncategorized")
                            : "Uncategorized"}
                          {" · Shown by "}
                          {}
                          {article.helpcenterEnabledBy
                            ? resolve(article.helpcenterEnabledBy)
                            : "—"}
                          {" · "}
                          {formatWorkspaceTimestamp(article.helpcenterEnabledAt, timezone)}
                        </p>
                      </div>
                      <Button
                        size="small"
                        type="text"
                        icon={<ExportOutlined />}
                        disabled={!tenantId}
                        onClick={() =>
                          window.open(
                            `/help/${tenantId}/${article.id}`,
                            "_blank",
                            "noopener,noreferrer",
                          )
                        }
                      >
                        Open
                      </Button>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <Button
              onClick={() =>
                router.push(
                  "/dashboard/knowledge/contents?helpcenterEnabled=true",
                )
              }
            >
              Manage Help Center articles
            </Button>
          </>
        )}
      </div>
    </div>
  );
}
