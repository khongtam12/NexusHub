"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import { Button, Empty, Input, Skeleton, Tooltip } from "antd";
import { CopyOutlined, ExportOutlined, RightOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { formatServerTime } from "@/lib/datetime";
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
import { knowledgePublicService, type HelpCenterCategory } from "@/services/knowledge-public.service";

// knowledge-helpcenter-admin-plan-v0.1.md §4 P5. D8/D9 -- KHONG tu ve lai
// bang bai viet, KHONG co form tao/sua folder o day.
//
// knowledge-helpcenter-ui-polish-plan-v0.1.md §4:
// - D18: bo han Logo URL va Primary color khoi form;
// - D37: danh sach Categories phai co dau hieu ro rang la bam duoc;
// - D38: them khoi "Live articles" CHI DOC -- day la cho tra loi cau hoi
//   "ai da Show on Help Center, luc nao". Van khong phai bang quan ly
//   (khong sua/xoa/phan trang), nen tinh than D9 duoc giu.
const LIVE_ARTICLES_LIMIT = 50;

export function HelpCenterSettingsPage() {
  const router = useRouter();
  const tenantId = useActiveWorkspace();
  const { folders } = useKnowledgeFolders();
  const { resolve } = useTeammateNames();

  const [settings, setSettings] = useState<HelpCenterSettingsResponse | null>(null);
  const [siteName, setSiteName] = useState("");
  const [tagline, setTagline] = useState("");
  const [isLoading, setIsLoading] = useState(true);
  const [isSaving, setIsSaving] = useState(false);

  const [categories, setCategories] = useState<HelpCenterCategory[] | null>(null);
  const [liveArticles, setLiveArticles] = useState<ContentSummaryResponse[] | null>(null);
  const [liveTotal, setLiveTotal] = useState(0);

  const loadSettings = useCallback(async () => {
    setIsLoading(true);
    try {
      const result = await helpCenterSettingsService.getSettings();
      setSettings(result);
      setSiteName(result.siteName);
      setTagline(result.tagline ?? "");
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to load Help Center settings");
    } finally {
      setIsLoading(false);
    }
  }, []);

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
    settings !== null && (siteName !== settings.siteName || tagline !== (settings.tagline ?? ""));

  const handleSave = async () => {
    if (!siteName.trim()) {
      toast.error("Site name is required");
      return;
    }

    setIsSaving(true);
    try {
      const updated = await helpCenterSettingsService.updateSettings({
        siteName: siteName.trim(),
        tagline,
      });
      setSettings(updated);
      setSiteName(updated.siteName);
      setTagline(updated.tagline ?? "");
      toast.success("Help Center settings saved");
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to save Help Center settings");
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
    <div className="flex-1 overflow-y-auto p-6">
      <div className="mb-1 flex items-center justify-between">
        <h1 className="text-lg font-semibold text-white">Help Center</h1>
        <div className="flex items-center gap-2">
          <Button icon={<CopyOutlined />} disabled={!publicUrl} onClick={handleCopyLink}>
            Copy link
          </Button>
          <Button
            type="primary"
            icon={<ExportOutlined />}
            disabled={!publicUrl}
            onClick={() => window.open(publicUrl, "_blank", "noopener,noreferrer")}
          >
            View public page
          </Button>
        </div>
      </div>
      <p className="mb-6 text-xs text-slate-500">Public URL: {publicUrl || "—"}</p>

      {isLoading ? (
        <Skeleton active paragraph={{ rows: 6 }} />
      ) : (
        <>
          <div className="mb-6 rounded-xl border border-white/10 bg-white/[0.02] p-5">
            <h2 className="mb-4 text-sm font-semibold text-white">Branding</h2>

            <div className="mb-4">
              <label className="mb-1 block text-xs font-medium text-slate-400">Site name</label>
              <Input value={siteName} onChange={(e) => setSiteName(e.target.value)} maxLength={80} />
              <p className="mt-1 text-xs text-slate-500">
                Hiển thị ở góc trên trang Help Center và ở chân trang.
              </p>
            </div>

            <div className="mb-4">
              <label className="mb-1 block text-xs font-medium text-slate-400">Tagline</label>
              <Input value={tagline} onChange={(e) => setTagline(e.target.value)} maxLength={160} />
              {/* D21 -- tagline khong con la chu thich nho, no la DONG TIEU DE
                  LON giua dai hero cua trang chu. Noi ro de nguoi dung viet
                  cho dung vai tro. */}
              <p className="mt-1 text-xs text-slate-500">
                Dòng tiêu đề lớn giữa trang chủ Help Center. Ví dụ: &ldquo;Advice and answers from the
                Acme team&rdquo;.
              </p>
            </div>

            <div className="flex items-center justify-between">
              <span className="text-xs text-slate-500">
                {/* B2 -- truoc day dung new Date(...).toLocaleString(), lech
                    dung so gio cua mui gio nguoi xem (xem lib/datetime.ts). */}
                {settings?.updatedAt ? `Last updated ${formatServerTime(settings.updatedAt)}` : null}
              </span>
              <Button type="primary" loading={isSaving} disabled={!hasChanges} onClick={handleSave}>
                Save
              </Button>
            </div>
          </div>

          <div className="mb-6 rounded-xl border border-white/10 bg-white/[0.02] p-5">
            <h2 className="mb-1 text-sm font-semibold text-white">Categories</h2>
            <p className="mb-4 text-xs text-slate-500">
              Folders that have at least one published, Help Center-enabled article. To create or rename a
              category, use the folder tree in the sidebar.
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
                    {/* D37 -- truoc day chi la <button> phang, khong co dau
                        hieu nao cho biet bam duoc. Gio co nen sang khi hover,
                        con tro pointer, mui ten hien ra, va focus ring de
                        dung duoc bang ban phim. */}
                    <Tooltip title="Open in Content" placement="left">
                      <button
                        type="button"
                        onClick={() =>
                          router.push(
                            category.folderId
                              ? `/dashboard/knowledge/contents?folderId=${category.folderId}`
                              : "/dashboard/knowledge/contents"
                          )
                        }
                        className="group flex w-full cursor-pointer items-center justify-between gap-3 rounded-lg px-2 py-2.5 text-left text-sm text-slate-200 transition hover:bg-white/5 hover:text-white focus:outline-none focus-visible:ring-2 focus-visible:ring-orange-400/60"
                      >
                        <span className="min-w-0 truncate">{category.name}</span>
                        <span className="flex shrink-0 items-center gap-2">
                          <span className="text-xs text-slate-500">
                            {category.articleCount} {category.articleCount === 1 ? "article" : "articles"}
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
            <h2 className="mb-1 text-sm font-semibold text-white">Live articles</h2>
            <p className="mb-4 text-xs text-slate-500">
              Bài đang hiển thị công khai trên Help Center, kèm người đã bật và thời điểm bật.
              {liveTotal > LIVE_ARTICLES_LIMIT
                ? ` Hiển thị ${LIVE_ARTICLES_LIMIT} bài mới nhất trong tổng số ${liveTotal}.`
                : ""}
            </p>

            {liveArticles === null ? (
              <Skeleton active paragraph={{ rows: 3 }} title={false} />
            ) : liveArticles.length === 0 ? (
              <Empty description="No live articles yet" image={Empty.PRESENTED_IMAGE_SIMPLE} />
            ) : (
              <ul className="divide-y divide-white/5">
                {liveArticles.map((article) => (
                  <li key={article.id} className="flex items-center justify-between gap-4 py-2.5">
                    <div className="min-w-0">
                      <p className="truncate text-sm text-slate-200">{article.title}</p>
                      <p className="mt-0.5 text-xs text-slate-500">
                        {article.folderId
                          ? folderNameById.get(article.folderId) ?? "Uncategorized"
                          : "Uncategorized"}
                        {" · Shown by "}
                        {/* Bai bat co TU TRUOC D24 se co helpcenterEnabledBy
                            null -> hien "—", KHONG an bai di. */}
                        {article.helpcenterEnabledBy ? resolve(article.helpcenterEnabledBy) : "—"}
                        {" · "}
                        {formatServerTime(article.helpcenterEnabledAt)}
                      </p>
                    </div>
                    <Button
                      size="small"
                      type="text"
                      icon={<ExportOutlined />}
                      disabled={!tenantId}
                      onClick={() =>
                        window.open(`/help/${tenantId}/${article.id}`, "_blank", "noopener,noreferrer")
                      }
                    >
                      Open
                    </Button>
                  </li>
                ))}
              </ul>
            )}
          </div>

          <Button onClick={() => router.push("/dashboard/knowledge/contents?helpcenterEnabled=true")}>
            Manage Help Center articles
          </Button>
        </>
      )}
    </div>
  );
}
