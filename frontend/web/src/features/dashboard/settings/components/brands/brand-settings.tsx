"use client";

import { useEffect, useMemo, useState } from "react";
import { Button, Form, Input, Modal, Popconfirm, Select, Table, Tag } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { getChannelMeta } from "@/features/dashboard/inbox/utils/channel-meta";
import { brandService, type BrandResponse } from "@/services/brand.service";
import { channelService, type ChannelResponse } from "@/services/channel.service";
import { storageService } from "@/services/storage.service";

interface BrandFormValues {
  name: string;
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
      const uploaded = logoFile ? await storageService.uploadViaPresignedUrl(logoFile) : null;
      const payload = { name: name.trim(), logoUrl: uploaded?.url || logoUrl || null };
      if (brand) {
        await brandService.updateBrand(brand.id, payload);
      } else {
        await brandService.createBrand(payload);
      }
      toast.success(brand ? "Đã cập nhật brand" : "Đã tạo brand");
      onSaved();
    } catch (err) {
      console.error("Failed to save brand", err);
      toast.error("Không lưu được brand. Tên có thể đã tồn tại.");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Modal
      title={brand ? "Sửa brand" : "Tạo brand mới"}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Lưu"
      cancelText="Huỷ"
      destroyOnHidden
    >
      <Form form={form} layout="vertical" initialValues={{ name: brand?.name }} onFinish={handleSubmit}>
        <Form.Item
          name="name"
          label="Tên brand"
          rules={[
            { required: true, whitespace: true, message: "Nhập tên brand" },
            { max: 120, message: "Tối đa 120 ký tự" },
          ]}
        >
          <Input placeholder="VD: Acme Shop" autoFocus />
        </Form.Item>
        <Form.Item label="Logo (tuỳ chọn)">
          <input
            type="file"
            accept="image/*"
            className="text-sm text-slate-300"
            onChange={(e) => setLogoFile(e.target.files?.[0] || null)}
          />
          {logoUrl && !logoFile && (
            <div className="mt-2 flex items-center gap-3">
              <img src={logoUrl} alt="" className="h-8 w-8 rounded object-cover" />
              <Button size="small" type="text" danger onClick={() => setLogoUrl("")}>
                Xoá logo
              </Button>
            </div>
          )}
        </Form.Item>
      </Form>
    </Modal>
  );
}

function BrandSettingsContent() {
  const tenantId = useActiveWorkspace();
  const { isSuperAdmin, userRole } = usePermissions();
  const canEdit = isSuperAdmin || userRole === "ADMIN";

  const [brands, setBrands] = useState<BrandResponse[]>([]);
  const [channels, setChannels] = useState<ChannelResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);
  const [editing, setEditing] = useState<BrandResponse | "new" | null>(null);

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    Promise.all([brandService.listBrands(true), channelService.getChannelsByTenant(tenantId)])
      .then(([loadedBrands, loadedChannels]) => {
        if (cancelled) return;
        setBrands(loadedBrands);
        setChannels(loadedChannels);
      })
      .catch((err) => {
        console.error("Failed to load brands", err);
        if (!cancelled) toast.error("Không tải được danh sách brand");
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, reloadKey]);

  const reload = () => setReloadKey((current) => current + 1);

  const defaultBrand = useMemo(() => brands.find((brand) => brand.isDefault), [brands]);

  const channelBrandId = (channel: ChannelResponse) => channel.brandId || defaultBrand?.id;

  const channelCount = (brand: BrandResponse) =>
    channels.filter((channel) => channelBrandId(channel) === brand.id).length;

  const runAction = async (action: () => Promise<unknown>, success: string) => {
    try {
      await action();
      toast.success(success);
      reload();
    } catch (err) {
      console.error("Brand action failed", err);
      toast.error("Không thực hiện được thao tác");
    }
  };

  const handleAssign = async (channel: ChannelResponse, brandId: string) => {
    try {
      const updated = await channelService.assignBrand(channel.id, brandId);
      setChannels((current) =>
        current.map((item) => (item.id === channel.id ? { ...item, brandId: updated.brandId } : item))
      );
      toast.success("Đã gán brand cho kênh");
    } catch (err) {
      console.error("Failed to assign brand", err);
      toast.error("Không gán được brand");
    }
  };

  const brandOptions = brands.map((brand) => ({
    value: brand.id,
    label: brand.archived ? `${brand.name} (đã lưu trữ)` : brand.name,
    disabled: brand.archived,
  }));

  return (
    <div className="space-y-8 p-6">
      <section>
        <div className="mb-4 flex items-start justify-between gap-4">
          <div>
            <h2 className="mb-1 text-lg font-bold text-white">Brands</h2>
            <p className="text-sm text-slate-400">
              Quản lý các thương hiệu của workspace. Kênh chưa gán sẽ thuộc brand mặc định.
            </p>
          </div>
          {canEdit && (
            <Button type="primary" icon={<PlusOutlined />} onClick={() => setEditing("new")}>
              New brand
            </Button>
          )}
        </div>

        <Table<BrandResponse>
          rowKey="id"
          loading={isLoading}
          dataSource={brands}
          pagination={false}
          locale={{ emptyText: "Chưa có brand nào" }}
          columns={[
            {
              title: "Name",
              key: "name",
              render: (_, brand) => (
                <div className="flex items-center gap-2">
                  {brand.logoUrl && (
                    <img src={brand.logoUrl} alt="" className="h-6 w-6 rounded object-cover" />
                  )}
                  <span className={brand.archived ? "text-slate-500" : "text-white"}>{brand.name}</span>
                  {brand.isDefault && <Tag color="blue">Default</Tag>}
                  {brand.archived && <Tag>Archived</Tag>}
                </div>
              ),
            },
            {
              title: "Channels",
              key: "channels",
              width: 100,
              render: (_, brand) => channelCount(brand),
            },
            ...(canEdit
              ? [
                  {
                    title: "",
                    key: "actions",
                    width: 280,
                    render: (_: unknown, brand: BrandResponse) => (
                      <div className="flex justify-end gap-1">
                        <Button size="small" type="text" onClick={() => setEditing(brand)}>
                          Edit
                        </Button>
                        {!brand.isDefault && !brand.archived && (
                          <Button
                            size="small"
                            type="text"
                            onClick={() => runAction(() => brandService.setDefaultBrand(brand.id), "Đã đặt làm mặc định")}
                          >
                            Set default
                          </Button>
                        )}
                        {!brand.isDefault && !brand.archived && (
                          <Popconfirm
                            title="Lưu trữ brand này?"
                            description="Brand vẫn hiện trên hội thoại cũ nhưng không chọn được nữa."
                            onConfirm={() => runAction(() => brandService.archiveBrand(brand.id), "Đã lưu trữ brand")}
                            okText="Lưu trữ"
                            cancelText="Huỷ"
                          >
                            <Button size="small" type="text" danger>
                              Archive
                            </Button>
                          </Popconfirm>
                        )}
                        {brand.archived && (
                          <Button
                            size="small"
                            type="text"
                            onClick={() => runAction(() => brandService.unarchiveBrand(brand.id), "Đã khôi phục brand")}
                          >
                            Unarchive
                          </Button>
                        )}
                      </div>
                    ),
                  },
                ]
              : []),
          ]}
        />
      </section>

      <section>
        <h3 className="mb-1 text-base font-semibold text-white">Channels</h3>
        <p className="mb-4 text-sm text-slate-400">Chọn brand cho từng kênh.</p>
        <Table<ChannelResponse>
          rowKey="id"
          loading={isLoading}
          dataSource={channels}
          pagination={false}
          locale={{ emptyText: "Chưa có kênh nào" }}
          columns={[
            { title: "Channel", dataIndex: "displayName", key: "displayName" },
            {
              title: "Type",
              key: "type",
              width: 160,
              render: (_, channel) => getChannelMeta(channel.channelType).label,
            },
            {
              title: "Brand",
              key: "brand",
              width: 260,
              render: (_, channel) => (
                <Select
                  className="w-full"
                  disabled={!canEdit}
                  value={channelBrandId(channel)}
                  options={brandOptions}
                  onChange={(brandId) => handleAssign(channel, brandId)}
                />
              ),
            },
          ]}
        />
      </section>

      {editing && (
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
  return (
    <CrmAntdProvider>
      <BrandSettingsContent />
    </CrmAntdProvider>
  );
}
