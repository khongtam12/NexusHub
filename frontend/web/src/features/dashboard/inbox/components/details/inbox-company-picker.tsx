"use client";

import { useEffect, useState, type ReactNode } from "react";
import { Button, Form, Input, Modal, Select, Spin } from "antd";
import { PlusOutlined } from "@ant-design/icons";
import { companyService, type CompanyResponse } from "@/services/company.service";
import { contactService } from "@/services/contact.service";
import { usePermissions } from "@/hooks/use-permissions";
import { toast } from "@/components/ui/toast";
import { CrmAntdProvider } from "@/components/providers/antd-provider";

interface CompanyValue {
  id: string;
  name: string;
}

interface InboxCompanyPickerProps {
  contactId?: string;
  initialCompanyName?: string;
}

interface CreateCompanyFormValues {
  name: string;
  website?: string;
}

function CreateCompanyModal({
  isSubmitting,
  onSubmit,
  onClose,
}: {
  isSubmitting: boolean;
  onSubmit: (values: CreateCompanyFormValues) => void;
  onClose: () => void;
}) {
  const [form] = Form.useForm<CreateCompanyFormValues>();

  return (
    <Modal
      title="Create new company"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Create & link"
      cancelText="Cancel"
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={onSubmit}>
        <Form.Item
          name="name"
          label="Company name"
          rules={[{ required: true, message: "Enter company name" }]}
        >
          <Input placeholder="e.g. Acme Corp, FPT Software" autoFocus />
        </Form.Item>
        <Form.Item name="website" label="Website (optional)">
          <Input placeholder="e.g. https://acme.com" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

export function InboxCompanyPicker({ contactId, initialCompanyName }: InboxCompanyPickerProps) {
  const { hasPermission } = usePermissions();
  const canAccessContacts = hasPermission("data:access_lists");

  const [loadedCompany, setLoadedCompany] = useState<{
    contactId: string;
    company: CompanyValue | null;
  } | null>(null);
  const [options, setOptions] = useState<CompanyResponse[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [isBusy, setIsBusy] = useState(false);
  const [search, setSearch] = useState("");
  const [showCreateModal, setShowCreateModal] = useState(false);

  const value: CompanyValue | null =
    contactId && loadedCompany?.contactId === contactId
      ? loadedCompany.company
      : initialCompanyName
        ? { id: "initial", name: initialCompanyName }
        : null;

  // Sync when contact changes
  useEffect(() => {
    if (!contactId || !canAccessContacts) {
      return;
    }
    let cancelled = false;
    contactService
      .getContactById(contactId)
      .then((res) => {
        if (cancelled) return;
        if (res?.companyId && res?.companyName) {
          setLoadedCompany({ contactId, company: { id: res.companyId, name: res.companyName } });
        } else if (initialCompanyName) {
          setLoadedCompany({ contactId, company: { id: "initial", name: initialCompanyName } });
        } else {
          setLoadedCompany({ contactId, company: null });
        }
      })
      .catch((err) => {
        console.error("Failed to load contact company", err);
        if (!cancelled && initialCompanyName) {
          setLoadedCompany({ contactId, company: { id: "initial", name: initialCompanyName } });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [contactId, initialCompanyName, canAccessContacts]);

  // Search companies on input
  useEffect(() => {
    if (!canAccessContacts) return;
    let cancelled = false;
    const timer = window.setTimeout(() => {
      setIsLoading(true);
      companyService
        .listCompanies({ q: search || undefined, size: 20 })
        .then((page) => {
          if (!cancelled) setOptions(page.content);
        })
        .catch((err) => console.error("Failed to search companies", err))
        .finally(() => {
          if (!cancelled) setIsLoading(false);
        });
    }, 0);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [search, canAccessContacts]);

  const handleSelectCompany = async (selected?: { value: string; label: ReactNode }) => {
    if (!contactId) {
      toast.error("No contact associated with this conversation");
      return;
    }
    const newCompanyId = selected ? String(selected.value) : null;
    const newCompanyName = selected ? String(selected.label) : undefined;

    try {
      setIsBusy(true);
      await contactService.linkCompany(contactId, newCompanyId);
      if (newCompanyId && newCompanyName) {
        setLoadedCompany({ contactId, company: { id: newCompanyId, name: newCompanyName } });
        toast.success(`Linked company "${newCompanyName}"`);
      } else {
        setLoadedCompany({ contactId, company: null });
        toast.success("Company unlinked");
      }
    } catch (err) {
      console.error("Failed to link company", err);
      toast.error("Failed to update company");
    } finally {
      setIsBusy(false);
    }
  };

  const handleCreateCompany = async (values: CreateCompanyFormValues) => {
    if (!contactId) {
      toast.error("No contact associated with this conversation");
      return;
    }
    try {
      setIsBusy(true);
      const newCompany = await companyService.createCompany({
        name: values.name.trim(),
        website: values.website?.trim() || undefined,
      });
      await contactService.linkCompany(contactId, newCompany.id);
      setLoadedCompany({ contactId, company: { id: newCompany.id, name: newCompany.name } });
      setShowCreateModal(false);
      toast.success(`Created & linked company "${newCompany.name}"`);
    } catch (err) {
      console.error("Failed to create company", err);
      toast.error("Failed to create new company");
    } finally {
      setIsBusy(false);
    }
  };

  if (!canAccessContacts) {
    return (
      <span className="text-xs text-slate-400">
        {initialCompanyName || "No company linked"}
      </span>
    );
  }

  return (
    <CrmAntdProvider>
      <div className="flex items-center gap-1.5 w-full">
        <Select
          labelInValue
          showSearch
          allowClear
          size="small"
          placeholder="No company linked"
          className="w-full text-xs"
          value={value ? { value: value.id, label: value.name } : undefined}
          disabled={!contactId || isBusy}
          filterOption={false}
          loading={isLoading}
          notFoundContent={isLoading ? <Spin size="small" /> : "No companies found"}
          onSearch={setSearch}
          onChange={handleSelectCompany}
          options={options.map((company) => ({ value: company.id, label: company.name }))}
        />
        <Button
          size="small"
          icon={<PlusOutlined className="text-xs" />}
          title="Create new company"
          disabled={!contactId || isBusy}
          onClick={() => setShowCreateModal(true)}
          className="shrink-0 flex items-center justify-center w-6 h-6"
        />
      </div>

      {showCreateModal && (
        <CreateCompanyModal
          isSubmitting={isBusy}
          onSubmit={handleCreateCompany}
          onClose={() => setShowCreateModal(false)}
        />
      )}
    </CrmAntdProvider>
  );
}

