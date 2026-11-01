"use client";

import { useCallback, useEffect, useState } from "react";
import { Button, Drawer, Popconfirm, Tabs } from "antd";
import { DeleteOutlined, EditOutlined } from "@ant-design/icons";
import { companyService, type CompanyResponse } from "@/services/company.service";
import { toast } from "@/components/ui/toast";
import { Avatar } from "@/components/ui/avatar";
import { CompanyFormModal, type CompanyFormValues } from "./company-form-modal";
import { CompanyAttributesTab } from "./company-attributes-tab";
import { CompanyTagsTab } from "./company-tags-tab";

interface CompanyDetailPanelProps {
  companyId: string;
  onClose: () => void;
  onChanged: () => void;
}

export function CompanyDetailPanel({ companyId, onClose, onChanged }: CompanyDetailPanelProps) {
  const [company, setCompany] = useState<CompanyResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [showEditModal, setShowEditModal] = useState(false);
  const [isMutating, setIsMutating] = useState(false);

  const loadCompany = useCallback(() => {
    setIsLoading(true);
    return companyService
      .getCompanyById(companyId)
      .then(setCompany)
      .catch((err) => {
        console.error("Failed to load company", err);
        toast.error("Không tải được thông tin company");
      })
      .finally(() => setIsLoading(false));
  }, [companyId]);

  useEffect(() => {
    loadCompany();
  }, [loadCompany]);

  const handleEditSubmit = async (values: CompanyFormValues) => {
    try {
      setIsMutating(true);
      const updated = await companyService.updateCompany(companyId, values);
      setCompany(updated);
      setShowEditModal(false);
      toast.success("Đã cập nhật company");
      onChanged();
    } catch (err) {
      console.error("Failed to update company", err);
      toast.error("Không cập nhật được company");
    } finally {
      setIsMutating(false);
    }
  };

  const handleDelete = async () => {
    try {
      setIsMutating(true);
      await companyService.deleteCompany(companyId);
      toast.success("Đã xoá company");
      onChanged();
      onClose();
    } catch (err) {
      console.error("Failed to delete company", err);
      toast.error("Không xoá được company");
    } finally {
      setIsMutating(false);
    }
  };

  return (
    <>
      <Drawer
        open
        onClose={onClose}
        size={440}
        styles={{ body: { padding: 0 }, header: { background: "#0e0f15" } }}
        title={
          isLoading || !company ? null : (
            <div className="flex items-center gap-3">
              <Avatar seed={company.id} name={company.name} size={40} shape="rounded" />
              <div className="min-w-0 text-base font-bold text-white">{company.name}</div>
            </div>
          )
        }
      >
        {isLoading || !company ? (
          <div className="flex h-full items-center justify-center text-sm text-slate-500">
            <div className="flex items-center gap-2">
              <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
              <span>Đang tải...</span>
            </div>
          </div>
        ) : (
          <div className="flex h-full flex-col">
            <div className="flex items-center gap-2 border-b border-white/5 px-5 py-3">
              <Button icon={<EditOutlined />} onClick={() => setShowEditModal(true)}>
                Edit
              </Button>
              <Popconfirm
                title="Xoá company này?"
                description="Mọi contact đang gán company này sẽ tự động gỡ liên kết. Hành động này không thể hoàn tác."
                onConfirm={handleDelete}
                okText="Xoá"
                cancelText="Huỷ"
                okButtonProps={{ danger: true }}
              >
                <Button danger icon={<DeleteOutlined />} className="ml-auto">
                  Delete
                </Button>
              </Popconfirm>
            </div>

            <div className="space-y-3 border-b border-white/5 p-5 text-sm">
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Website</span>
                <span className="text-slate-200">{company.website || "-"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Company industry</span>
                <span className="text-slate-200">{company.industry || "-"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Company size</span>
                <span className="text-slate-200">{company.size ?? "-"}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">People</span>
                <span className="text-slate-200">{company.contactCount ?? 0}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Created</span>
                <span className="text-slate-200">{new Date(company.createdAt).toLocaleString("vi-VN")}</span>
              </div>
            </div>

            <div className="flex-1 overflow-y-auto px-5 py-4">
              <Tabs
                defaultActiveKey="attributes"
                items={[
                  {
                    key: "attributes",
                    label: "Attributes",
                    children: (
                      <CompanyAttributesTab
                        companyId={company.id}
                        values={company.customAttributes || {}}
                        onSaved={loadCompany}
                      />
                    ),
                  },
                  {
                    key: "tags",
                    label: "Tags",
                    children: (
                      <CompanyTagsTab companyId={company.id} onChanged={loadCompany} />
                    ),
                  },
                ]}
              />
            </div>
          </div>
        )}
      </Drawer>

      {company && showEditModal && (
        <CompanyFormModal
          company={company}
          isSubmitting={isMutating}
          onSubmit={handleEditSubmit}
          onClose={() => setShowEditModal(false)}
        />
      )}
    </>
  );
}
