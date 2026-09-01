"use client";

import { useEffect, useState } from "react";
import { Button, Checkbox, Divider, Form, Input, InputNumber, Modal, Select, TreeSelect } from "antd";
import { FolderAddOutlined, LockOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { knowledgeFolderService } from "@/services/knowledge-folder.service";
import { knowledgeSourceService } from "@/services/knowledge-source.service";
import { githubConnectionService, type GithubRepoResponse } from "@/services/github-connection.service";
import { buildFolderTreeData } from "../lib/folder-tree";
import { MAX_ALLOWED_GITHUB_FILES } from "../lib/github-config";

interface GithubRepoPickerModalProps {
  connectionId: string;
  onClose: () => void;
  // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md, D6)
  // -- kèm runId để nơi gọi seed activeRuns, cho SourceProgressCell hiện
  // tiến trình NGAY lúc vừa tạo, không phải đợi bấm "Sync now" lại. runId
  // undefined nếu lần sync đầu lỗi thẳng (không có run nào để theo dõi).
  onCreated: (sourceId: string, runId?: string) => void;
}

interface FormValues {
  name: string;
  repoKey: string; // "owner/name", TreeSelect/Select cần 1 value đơn
  branch: string;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  // Giai đoạn B7 -- để trống = backend tự dùng trần cứng (200).
  maxFiles?: number;
  folderId?: string;
  contentType: "PUBLIC_ARTICLE" | "INTERNAL_ARTICLE" | "SNIPPET";
  autoPublish?: boolean;
  defaultFinEnabled?: boolean;
  defaultCopilotEnabled?: boolean;
}

// Giai đoạn B5 P4 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- thay
// 2 ô "Owner"/"Repository" gõ tay (B4, connector "public repo") bằng 1 danh
// sách chọn ĐÚNG repo App đã được cấp quyền (D8) -- không tự bịa/gõ nhầm
// tên repo không có quyền.
export function GithubRepoPickerModal({ connectionId, onClose, onCreated }: GithubRepoPickerModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [repos, setRepos] = useState<GithubRepoResponse[] | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const { folders, reload: reloadFolders } = useKnowledgeFolders();
  const [newFolderName, setNewFolderName] = useState("");
  const [isCreatingFolder, setIsCreatingFolder] = useState(false);
  const folderTreeData = buildFolderTreeData(folders);

  useEffect(() => {
    githubConnectionService
      .listRepos()
      .then(setRepos)
      .catch((err) => {
        toast.error(err instanceof ApiError ? err.message : "Failed to load repositories");
        setRepos([]);
      });
  }, []);

  const handleRepoChange = (repoKey: string) => {
    const repo = repos?.find((r) => `${r.owner}/${r.name}` === repoKey);
    if (!repo) return;
    // Prefill name/branch từ chính repo đã chọn -- người dùng vẫn sửa được,
    // chỉ đỡ phải gõ lại thông tin đã có sẵn.
    if (!form.getFieldValue("name")) {
      form.setFieldValue("name", repo.name);
    }
    form.setFieldValue("branch", repo.defaultBranch);
  };

  const handleCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) return;
    setIsCreatingFolder(true);
    try {
      const parentId = form.getFieldValue("folderId") ?? null;
      const created = await knowledgeFolderService.createFolder({ parentId, name });
      await reloadFolders();
      form.setFieldValue("folderId", created.id);
      setNewFolderName("");
      toast.success(`Folder "${created.name}" created`);
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create folder");
    } finally {
      setIsCreatingFolder(false);
    }
  };

  const handleFinish = async (values: FormValues) => {
    const [owner, repo] = values.repoKey.split("/");
    setIsSubmitting(true);
    try {
      const config = JSON.stringify({
        owner,
        repo,
        branch: values.branch.trim(),
        connectionId,
        includePatterns: values.includePatterns?.length ? values.includePatterns : undefined,
        excludePatterns: values.excludePatterns?.length ? values.excludePatterns : undefined,
        pruneMissing: values.pruneMissing ?? false,
        maxFiles: values.maxFiles,
      });
      const source = await knowledgeSourceService.createSource({
        connectorKind: "GITHUB",
        name: values.name.trim(),
        config,
        contentType: values.contentType,
        folderId: values.folderId ?? null,
        autoPublish: values.autoPublish,
        defaultFinEnabled: values.defaultFinEnabled,
        defaultCopilotEnabled: values.defaultCopilotEnabled,
      });
      try {
        // Giai đoạn B7 (D6/D9) -- syncSource() trả 202 NGAY (sync còn chạy
        // nền) -- KHÔNG được báo "and synced" (thì quá khứ, sai sự thật lúc
        // này). Giữ lại runId để nơi gọi seed tiến trình live.
        const { runId } = await knowledgeSourceService.syncSource(source.id);
        toast.success("Source created — syncing…");
        onCreated(source.id, runId);
      } catch {
        toast.warning("Source created, but the first sync failed — retry from Manage sources");
        onCreated(source.id);
      }
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Failed to create source");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Modal
      title="Add source from GitHub"
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Create"
      okButtonProps={{ disabled: repos === null || repos.length === 0 }}
      width={560}
    >
      <Form
        form={form}
        layout="vertical"
        onFinish={handleFinish}
        initialValues={{ contentType: "PUBLIC_ARTICLE", pruneMissing: false, autoPublish: false, defaultFinEnabled: false, defaultCopilotEnabled: false }}
      >
        <Form.Item
          name="repoKey"
          label="Repository"
          rules={[{ required: true, message: "Select a repository" }]}
        >
          <Select
            loading={repos === null}
            placeholder={repos !== null && repos.length === 0 ? "No repositories granted to this App" : "Select a repository"}
            showSearch
            optionFilterProp="label"
            onChange={handleRepoChange}
            options={(repos ?? []).map((r) => ({
              value: `${r.owner}/${r.name}`,
              label: `${r.owner}/${r.name}`,
              icon: r.privateRepo ? <LockOutlined /> : undefined,
            }))}
            optionRender={(option) => (
              <div className="flex items-center gap-2">
                {(option.data as { icon?: React.ReactNode }).icon}
                <span>{option.label}</span>
              </div>
            )}
          />
        </Form.Item>
        {repos !== null && repos.length === 0 && (
          <div className="-mt-2 mb-4 text-xs text-slate-500">
            No repositories are granted to this App yet. Go to{" "}
            <a
              href="https://github.com/settings/installations"
              target="_blank"
              rel="noopener noreferrer"
              className="text-orange-400 underline"
            >
              GitHub → Installed Apps
            </a>{" "}
            to grant access to more repositories.
          </div>
        )}

        <Form.Item name="name" label="Name" rules={[{ required: true, message: "Enter a name" }]}>
          <Input placeholder="e.g. Internal docs" />
        </Form.Item>

        <Form.Item name="branch" label="Branch" rules={[{ required: true, message: "Enter a branch" }]}>
          <Input placeholder="main" />
        </Form.Item>

        <Form.Item name="includePatterns" label="Only sync paths containing (optional)">
          <Select mode="tags" open={false} placeholder="e.g. .md — press Enter to add" tokenSeparators={[","]} />
        </Form.Item>
        <Form.Item name="excludePatterns" label="Skip paths containing (optional)">
          <Select mode="tags" open={false} placeholder="e.g. /vendor/ — press Enter to add" tokenSeparators={[","]} />
        </Form.Item>
        <Form.Item name="pruneMissing" valuePropName="checked">
          <Checkbox>Archive articles for files no longer found in the repo on future syncs</Checkbox>
        </Form.Item>

        <Form.Item
          name="maxFiles"
          label="Max files per sync (optional)"
          rules={[{ type: "number", min: 1, max: MAX_ALLOWED_GITHUB_FILES }]}
        >
          <InputNumber className="!w-full" min={1} max={MAX_ALLOWED_GITHUB_FILES} placeholder={`Up to ${MAX_ALLOWED_GITHUB_FILES}`} />
        </Form.Item>

        <Form.Item name="folderId" label="Folder">
          <TreeSelect
            allowClear
            showSearch
            treeDefaultExpandAll
            placeholder="No folder (uncategorized)"
            treeData={folderTreeData}
            treeNodeFilterProp="title"
            popupRender={(menu) => (
              <>
                {menu}
                <Divider style={{ margin: "8px 0" }} />
                <div className="flex gap-2 px-2 pb-2" onKeyDown={(e) => e.stopPropagation()}>
                  <Input
                    size="small"
                    placeholder="New folder name"
                    value={newFolderName}
                    onChange={(e) => setNewFolderName(e.target.value)}
                    onPressEnter={handleCreateFolder}
                  />
                  <Button
                    size="small"
                    type="text"
                    icon={<FolderAddOutlined />}
                    loading={isCreatingFolder}
                    disabled={!newFolderName.trim()}
                    onClick={handleCreateFolder}
                  >
                    Add
                  </Button>
                </div>
              </>
            )}
          />
        </Form.Item>

        <Form.Item name="contentType" label="Creates content of type" rules={[{ required: true }]}>
          <Select
            options={[
              { value: "PUBLIC_ARTICLE", label: "Public article" },
              { value: "INTERNAL_ARTICLE", label: "Internal article" },
              { value: "SNIPPET", label: "Snippet" },
            ]}
          />
        </Form.Item>

        {/* Giai đoạn G1 -- cảnh báo NGUYÊN VĂN, cùng nội dung với create-source-modal.tsx. */}
        <Form.Item name="autoPublish" valuePropName="checked" className="mb-1">
          <Checkbox>Automatically publish content from this source</Checkbox>
        </Form.Item>
        <div className="-mt-1 mb-4 rounded-lg border border-amber-400/20 bg-amber-400/[0.06] px-3 py-2.5 text-xs text-amber-200/90">
          Nội dung từ nguồn này sẽ được xuất bản và dùng để trả lời khách hàng mà không qua duyệt tay.
        </div>

        <Form.Item shouldUpdate={(prev, cur) => prev.autoPublish !== cur.autoPublish} className="mb-0">
          {() =>
            form.getFieldValue("autoPublish") ? (
              <div className="mb-4 flex flex-col gap-1 pl-1">
                <Form.Item name="defaultFinEnabled" valuePropName="checked" className="mb-0">
                  <Checkbox>Enable for Fin (AI agent)</Checkbox>
                </Form.Item>
                <Form.Item name="defaultCopilotEnabled" valuePropName="checked" className="mb-0">
                  <Checkbox>Enable for Copilot</Checkbox>
                </Form.Item>
              </div>
            ) : null
          }
        </Form.Item>
      </Form>
    </Modal>
  );
}
