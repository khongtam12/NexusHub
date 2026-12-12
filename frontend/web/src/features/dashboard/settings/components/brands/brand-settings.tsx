"use client";

import { useEffect, useMemo, useState } from "react";
import { Button, Form, Input, Modal, Popconfirm, Select } from "antd";
import { LockOutlined, PlusOutlined } from "@ant-design/icons";
import { SettingsIcon } from "../ui/settings-icon";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { getChannelMeta } from "@/features/dashboard/inbox/utils/channel-meta";
import { brandService, type BrandResponse } from "@/services/brand.service";
import { ApiError } from "@/services/api";
import {
  channelService,
  type ChannelResponse,
} from "@/services/channel.service";
import { storageService } from "@/services/storage.service";
import { useRouter } from "next/navigation";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";

interface BrandFormValues {
  name: string;
}

function brandActionError(error: unknown, fallback: string): string | null {
  if (!(error instanceof ApiError)) return fallback;
  if (error.code === "BRAND_NAME_ALREADY_EXISTS")
    return "A brand with this name already exists.";
  if (error.code === "PLAN_UPGRADE_REQUIRED")
    return "Your current plan does not allow this brand action.";
  if (
    error.status === 403 &&
    (error.code === "SUBSCRIPTION_EXPIRED" ||
      error.code === "SUBSCRIPTION_SUSPENDED" ||
      error.message?.toLowerCase().includes("subscription has expired") ||
      error.message?.toLowerCase().includes("subscription is suspended"))
  ) {
    // api.ts already displays the exact subscription error toast for 403 responses.
    return null;
  }
  if (error.status === 403)
    return "You don't have permission to perform this brand action.";
  return fallback;
}

function BrandModal({
  brand,
  onClose,
  onSaved,
}: {
  brand: BrandResponse | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [form] = Form.useForm<BrandFormValues>();
  const [logoFile, setLogoFile] = useState<File | null>(null);
  const [logoUrl, setLogoUrl] = useState(brand?.logoUrl || "");
  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleSubmit = async ({ name }: BrandFormValues) => {
    try {
      setIsSubmitting(true);
      const uploadedUrl = logoFile
        ? await storageService.uploadImageAsset(logoFile, "brand")
        : null;
      const payload = {
        name: name.trim(),
        logoUrl: uploadedUrl || logoUrl || null,
      };
      if (brand) {
        await brandService.updateBrand(brand.id, payload);
      } else {
        await brandService.createBrand(payload);
      }
      toast.success(
        brand ? "Brand updated successfully" : "Brand created successfully",
      );
      onSaved();
    } catch (err) {
      console.error("Failed to save brand", err);
      const msg = brandActionError(err, "Failed to save brand.");
      if (msg) toast.error(msg);
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Modal
      title={brand ? "Edit brand" : "Create new brand"}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Save changes"
      cancelText="Cancel"
      destroyOnHidden
      className="custom-dark-modal"
    >
      <Form
        form={form}
        layout="vertical"
        initialValues={{ name: brand?.name }}
        onFinish={handleSubmit}
        className="pt-2"
      >
        <Form.Item
          name="name"
          label={
            <span className="text-xs font-semibold text-slate-300">
              Brand name
            </span>
          }
          rules={[
            {
              required: true,
              whitespace: true,
              message: "Please enter brand name",
            },
            { max: 120, message: "Maximum 120 characters" },
          ]}
        >
          <Input
            placeholder="e.g. Acme Support, Global Store..."
            autoFocus
            className="rounded-xl border-white/10 bg-[#0d0e12] py-2 text-sm text-white"
          />
        </Form.Item>
        <Form.Item
          label={
            <span className="text-xs font-semibold text-slate-300">
              Brand logo (Optional)
            </span>
          }
        >
          <div className="space-y-3">
            <input
              type="file"
              accept="image/png,image/jpeg,image/webp,image/gif"
              className="block w-full text-xs text-slate-400 file:mr-3 file:rounded-lg file:border-0 file:bg-white/10 file:px-3 file:py-1.5 file:text-xs file:font-semibold file:text-slate-200 hover:file:bg-white/15"
              onChange={(e) => setLogoFile(e.target.files?.[0] || null)}
            />
            {logoUrl && !logoFile && (
              <div className="flex items-center gap-3 p-2 rounded-xl bg-white/5 border border-white/5 w-fit">
                <img
                  src={logoUrl}
                  alt=""
                  className="h-8 w-8 rounded-lg object-cover ring-1 ring-white/10"
                />
                <Button
                  size="small"
                  type="text"
                  danger
                  onClick={() => setLogoUrl("")}
                >
                  Remove logo
                </Button>
              </div>
            )}
          </div>
        </Form.Item>
      </Form>
    </Modal>
  );
}

function BrandSettingsContent({ tenantId }: { tenantId: string }) {
  const router = useRouter();
  const plan = useSubscriptionEntitlements();
  const { can, isLoading: permissionsLoading } = usePermissions();
  const canEdit = !permissionsLoading && can(PERMISSIONS.settings.general);
  const canManageChannels = canEdit && can(PERMISSIONS.settings.messenger);

  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [brandResult, setBrandResult] = useState<{
    revision: number;
    data: BrandResponse[] | null;
  }>();
  const [channelState, setChannelState] = useState<
    "loading" | "loaded" | "failed"
  >("loading");
  const [reloadKey, setReloadKey] = useState(0);
  const [editing, setEditing] = useState<BrandResponse | "new" | null>(null);
  const [syncingChannelId, setSyncingChannelId] = useState<string | null>(null);
  const currentBrandResult =
    brandResult?.revision === reloadKey ? brandResult : undefined;
  const isLoading = permissionsLoading || (canEdit && !currentBrandResult);
  const brandsFailed = currentBrandResult?.data === null;
  const brands = useMemo(
    () => currentBrandResult?.data ?? [],
    [currentBrandResult],
  );

  useEffect(() => {
    if (!tenantId || !canEdit) return;
    let cancelled = false;
    brandService
      .listBrands(true)
      .then((loadedBrands) => {
        if (cancelled) return;
        setBrandResult({ revision: reloadKey, data: loadedBrands });
      })
      .catch((err) => {
        console.error("Failed to load brands", err);
        if (!cancelled) setBrandResult({ revision: reloadKey, data: null });
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, canEdit, reloadKey]);

  useEffect(() => {
    if (!tenantId || !canManageChannels) return;
    let cancelled = false;
    channelService
      .getChannelsByTenant(tenantId)
      .then((loadedChannels) => {
        if (cancelled) return;
        setChannels(loadedChannels);
        setChannelState("loaded");
      })
      .catch((err) => {
        if (cancelled) return;
        console.error("Failed to load channels for brand settings", err);
        setChannels([]);
        setChannelState("failed");
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, canManageChannels]);

  const reload = () => setReloadKey((current) => current + 1);
  const defaultBrand = useMemo(
    () => brands.find((brand) => brand.isDefault),
    [brands],
  );
  const channelBrandId = (channel: ChannelResponse) =>
    channel.brandId || defaultBrand?.id;
  const channelCount = (brand: BrandResponse) =>
    channels.filter((channel) => channelBrandId(channel) === brand.id).length;
  const activeBrandCount = brands.filter((brand) => !brand.archived).length;
  const canAddBrand =
    !plan.loading &&
    !isLoading &&
    !brandsFailed &&
    plan.canAddWithinQuota("MAX_BRANDS", activeBrandCount);

  const handleCreateBrand = () => {
    if (!canEdit || isLoading || brandsFailed || plan.loading) return;
    if (canAddBrand) {
      setEditing("new");
      return;
    }
    window.dispatchEvent(
      new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
        detail: { requirementKey: "MAX_BRANDS" },
      }),
    );
  };

  const runAction = async (action: () => Promise<unknown>, success: string) => {
    try {
      await action();
      toast.success(success);
      reload();
    } catch (err) {
      console.error("Brand action failed", err);
      const msg = brandActionError(err, "Brand action failed.");
      if (msg) toast.error(msg);
    }
  };

  const handleAssign = async (channel: ChannelResponse, brandId: string) => {
    if (!canManageChannels) return;
    try {
      const updated = await channelService.assignBrand(channel.id, brandId);
      setChannels((current) =>
        current.map((item) =>
          item.id === channel.id ? { ...item, brandId: updated.brandId } : item,
        ),
      );
      toast.success("Channel assigned to brand");
    } catch (err) {
      console.error("Failed to assign brand", err);
      toast.error("Failed to assign brand");
    }
  };

  const handleTelegramSync = async (channel: ChannelResponse) => {
    if (!canManageChannels) return;
    try {
      setSyncingChannelId(channel.id);
      const result = await channelService.syncTelegramBrand(channel.id);
      if (result.errors.length === 0) {
        toast.success(
          result.photoSkippedReason === "NO_LOGO"
            ? `Bot name updated to "${result.brandName}". The brand has no logo, so the photo was kept.`
            : `Bot name and photo updated from brand "${result.brandName}"`,
        );
      } else if (result.nameUpdated || result.photoUpdated) {
        toast.warning(`Partly synced: ${result.errors.join(" ")}`);
      } else {
        toast.error(result.errors.join(" "));
      }
    } catch (err) {
      console.error("Failed to sync brand to Telegram", err);
      toast.error(
        err instanceof ApiError && err.message
          ? err.message
          : "Failed to sync brand to Telegram",
      );
    } finally {
      setSyncingChannelId(null);
    }
  };

  const brandOptions = brands.map((brand) => ({
    value: brand.id,
    label: brand.archived ? `${brand.name} (Archived)` : brand.name,
    disabled: brand.archived,
  }));

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* Top Header Bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon name="brands" className="h-4.5 w-4.5 text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold text-white tracking-tight">
              Brands
            </h1>
            <p className="text-xs text-slate-400 hidden sm:block">
              Manage workspace brands. Unassigned channels automatically belong
              to the default brand.
            </p>
          </div>
        </div>

        {canEdit && (
          <button
            type="button"
            onClick={handleCreateBrand}
            title={
              canAddBrand
                ? "Create another brand"
                : "Your plan's brand limit has been reached"
            }
            className={`flex items-center gap-1.5 rounded-xl px-4 py-2 text-xs font-semibold transition cursor-pointer ${
              canAddBrand
                ? "bg-indigo-600 text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/20"
                : "border border-white/15 bg-white/5 text-slate-200 hover:bg-white/10 hover:text-white"
            }`}
          >
            <PlusOutlined className="text-xs" />
            <span>New brand</span>
            {!canAddBrand && <LockOutlined className="text-[11px]" />}
          </button>
        )}
      </div>

      {/* Main Content Area */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6">
        {/* Section 1: Brand List */}
        <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
          <div>
            <h2 className="text-sm font-bold text-white tracking-tight">
              Existing brands
            </h2>
            <p className="text-xs text-slate-400 mt-0.5">
              Brands represent your customer-facing identities and appearance
              across connected channels.
            </p>
          </div>

          {isLoading ? (
            <div className="py-8 text-center text-xs text-slate-500">
              <div className="h-5 w-5 mx-auto mb-2 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
              Loading brands...
            </div>
          ) : !canEdit ? (
            <p className="py-6 text-center text-xs text-slate-400">
              You do not have permission to manage workspace brands.
            </p>
          ) : brandsFailed ? (
            <p className="py-4 text-center text-xs text-slate-400">
              Unable to load brands. Please try again.
            </p>
          ) : brands.length === 0 ? (
            <div className="py-8 text-center text-xs text-slate-500 italic bg-white/2 rounded-xl border border-dashed border-white/5">
              No brands created yet. Click &quot;New brand&quot; to add your
              first brand.
            </div>
          ) : (
            <div className="divide-y divide-white/5">
              {brands.map((brand) => {
                const count = channelCount(brand);
                return (
                  <div
                    key={brand.id}
                    className="flex items-center justify-between gap-4 py-3 first:pt-0 last:pb-0"
                  >
                    <div className="flex items-center gap-3 min-w-0">
                      {brand.logoUrl ? (
                        <img
                          src={brand.logoUrl}
                          alt=""
                          className="h-8 w-8 rounded-lg object-cover ring-1 ring-white/10 shrink-0"
                        />
                      ) : (
                        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-indigo-500/10 text-xs font-bold text-indigo-400 border border-indigo-500/20">
                          {brand.name.slice(0, 2).toUpperCase()}
                        </div>
                      )}
                      <div className="min-w-0">
                        <div className="flex items-center gap-2">
                          <span
                            className={`text-xs md:text-sm font-semibold truncate ${brand.archived ? "text-slate-500 line-through" : "text-white"}`}
                          >
                            {brand.name}
                          </span>
                          {brand.isDefault && (
                            <span className="inline-flex items-center rounded-md px-1.5 py-0.5 text-[10px] font-medium bg-emerald-500/15 text-emerald-300 border border-emerald-500/25">
                              Default
                            </span>
                          )}
                          {brand.archived && (
                            <span className="inline-flex items-center rounded-md px-1.5 py-0.5 text-[10px] font-medium bg-amber-500/15 text-amber-300 border border-amber-500/25">
                              Archived
                            </span>
                          )}
                        </div>
                        {canManageChannels && channelState === "loaded" && (
                          <p className="text-[11px] text-slate-400 mt-0.5">
                            {count}{" "}
                            {count === 1
                              ? "connected channel"
                              : "connected channels"}
                          </p>
                        )}
                      </div>
                    </div>

                    {canEdit && (
                      <div className="flex items-center gap-1.5 shrink-0">
                        <button
                          type="button"
                          onClick={() => setEditing(brand)}
                          className="px-2.5 py-1 text-xs font-medium text-slate-300 hover:text-white bg-white/5 hover:bg-white/10 rounded-lg transition"
                        >
                          Edit
                        </button>
                        {!brand.isDefault && !brand.archived && (
                          <button
                            type="button"
                            onClick={() =>
                              runAction(
                                () => brandService.setDefaultBrand(brand.id),
                                "Set as default",
                              )
                            }
                            className="px-2.5 py-1 text-xs font-medium text-emerald-400 hover:text-emerald-300 bg-emerald-500/10 hover:bg-emerald-500/15 rounded-lg transition"
                          >
                            Set as default
                          </button>
                        )}
                        {!brand.isDefault && !brand.archived && (
                          <Popconfirm
                            title="Archive this brand?"
                            description="The brand will still appear on existing conversations but cannot be newly assigned."
                            onConfirm={() =>
                              runAction(
                                () => brandService.archiveBrand(brand.id),
                                "Brand archived",
                              )
                            }
                            okText="Archive"
                            cancelText="Cancel"
                          >
                            <button
                              type="button"
                              className="px-2.5 py-1 text-xs font-medium text-rose-400 hover:text-rose-300 bg-rose-500/10 hover:bg-rose-500/15 rounded-lg transition"
                            >
                              Archive
                            </button>
                          </Popconfirm>
                        )}
                        {brand.archived && (
                          <button
                            type="button"
                            onClick={() =>
                              canAddBrand
                                ? runAction(
                                    () => brandService.unarchiveBrand(brand.id),
                                    "Brand restored",
                                  )
                                : window.dispatchEvent(
                                    new CustomEvent(
                                      PLAN_UPGRADE_REQUIRED_EVENT,
                                      {
                                        detail: {
                                          requirementKey: "MAX_BRANDS",
                                        },
                                      },
                                    ),
                                  )
                            }
                            title={
                              canAddBrand
                                ? "Restore this brand"
                                : "Your plan's brand limit has been reached"
                            }
                            className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs font-medium text-slate-200 hover:text-white border border-white/15 bg-white/5 hover:bg-white/10 rounded-lg transition cursor-pointer"
                          >
                            <span>Restore</span>
                            {!canAddBrand && (
                              <LockOutlined className="text-[11px] text-slate-400" />
                            )}
                          </button>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </section>

        {/* Section 2: Assign Channel to Brand */}
        {canManageChannels && (
          <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
            <div>
              <h2 className="text-sm font-bold text-white tracking-tight">
                Assign channels to brands
              </h2>
              <p className="text-xs text-slate-400 mt-0.5">
                Messages received from each channel will automatically carry the
                assigned brand identity.
              </p>
            </div>

            {channelState === "loading" ? (
              <p className="py-4 text-center text-xs text-slate-400">
                Loading channels...
              </p>
            ) : channelState === "failed" ? (
              <p className="py-4 text-center text-xs text-slate-400">
                Unable to load channels. You can still manage brands above.
              </p>
            ) : channels.length === 0 ? (
              <p className="py-4 text-center text-xs text-slate-500 italic">
                No connected channels found in this workspace.
              </p>
            ) : (
              <div className="divide-y divide-white/5">
                {channels.map((channel) => {
                  const meta = getChannelMeta(channel.channelType);
                  const assignedBrand = brands.find(
                    (brand) => brand.id === channelBrandId(channel),
                  );
                  return (
                    <div
                      key={channel.id}
                      className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 py-3 first:pt-0 last:pb-0"
                    >
                      <div className="min-w-0">
                        <p className="text-xs md:text-sm font-semibold text-white truncate">
                          {channel.displayName}
                        </p>
                        <span className="inline-block mt-0.5 text-[11px] font-medium text-slate-400">
                          {meta.label}
                        </span>
                      </div>

                      <div className="flex w-full sm:w-auto shrink-0 items-center gap-2">
                        {canEdit &&
                          channel.channelType === "TELEGRAM" &&
                          channel.isActive &&
                          assignedBrand && (
                            <Popconfirm
                              title="Sync brand to Telegram?"
                              description={`The bot's name and profile photo will be replaced with the name and logo of "${assignedBrand.name}". Every customer chatting with this bot will see the change.`}
                              onConfirm={() => handleTelegramSync(channel)}
                              okText="Sync"
                              cancelText="Cancel"
                            >
                              <Button
                                size="small"
                                loading={syncingChannelId === channel.id}
                              >
                                Sync to Telegram
                              </Button>
                            </Popconfirm>
                          )}
                        <div className="w-full sm:w-64">
                          <Select
                            className="w-full"
                            disabled={isLoading || brandsFailed}
                            value={channelBrandId(channel)}
                            options={brandOptions}
                            onChange={(brandId) =>
                              handleAssign(channel, brandId)
                            }
                            placeholder="Select brand..."
                          />
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </section>
        )}
      </div>

      {canEdit && editing && (
        <BrandModal
          brand={editing === "new" ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            reload();
          }}
        />
      )}
    </div>
  );
}

export function BrandSettings() {
  const tenantId = useActiveWorkspace();
  return (
    <CrmAntdProvider>
      <BrandSettingsContent key={tenantId} tenantId={tenantId} />
    </CrmAntdProvider>
  );
}
