"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useEffect, useState } from "react";
import { Button, Drawer, Popconfirm, Tabs } from "antd";
import { DeleteOutlined, EditOutlined } from "@ant-design/icons";
import { companyService, type CompanyResponse } from "@/services/company.service";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ApiError } from "@/services/api";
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
  const timezone = useWorkspaceTimezone();
  const { can } = usePermissions();
  const canManageCompanies = can(PERMISSIONS.data.workspace);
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
        if (!(err instanceof ApiError && err.status === 403)) {
          toast.error("Failed to load company details.");
        }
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
      toast.success("Company updated.");
      onChanged();
    } catch (err) {
      console.error("Failed to update company", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to update company.");
      }
    } finally {
      setIsMutating(false);
    }
  };

  const handleDelete = async () => {
    try {
      setIsMutating(true);
      await companyService.deleteCompany(companyId);
      toast.success("Company deleted.");
      onChanged();
      onClose();
    } catch (err) {
      console.error("Failed to delete company", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to delete company.");
      }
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
              <span>Loading...</span>
            </div>
          </div>
        ) : (
          <div className="flex h-full flex-col">
            {canManageCompanies && (
              <div className="flex items-center gap-2 border-b border-white/5 px-5 py-3">
                <Button icon={<EditOutlined />} onClick={() => setShowEditModal(true)}>
                  Edit
                </Button>
                <Popconfirm
                  title="Delete this company?"
                  description="All contacts linked to this company will be unlinked. This action cannot be undone."
                  onConfirm={handleDelete}
                  okText="Delete"
                  cancelText="Cancel"
                  okButtonProps={{ danger: true }}
                >
                  <Button danger icon={<DeleteOutlined />} className="ml-auto">
                    Delete
                  </Button>
                </Popconfirm>
              </div>
            )}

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
                <span className="text-slate-200">
                  {formatWorkspaceTimestamp(company.createdAt, timezone, "en-US", {
                    month: "short",
                    day: "numeric",
                    year: "numeric",
                    hour: "2-digit",
                    minute: "2-digit",
                  })}
                </span>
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
