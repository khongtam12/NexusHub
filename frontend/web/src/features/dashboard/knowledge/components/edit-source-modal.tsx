"use client";

import { useState } from "react";
import {
  Checkbox,
  Divider,
  Form,
  Input,
  InputNumber,
  Modal,
  Select,
  TreeSelect,
} from "antd";
import { FolderAddOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import { knowledgeFolderService } from "@/services/knowledge-folder.service";
import {
  knowledgeSourceService,
  type CrawlMode,
  type SourceResponse,
} from "@/services/knowledge-source.service";
import {
  CRAWL_MODE_OPTIONS,
  MAX_ALLOWED_DEPTH,
  MAX_ALLOWED_PAGES,
  buildWebsiteConfig,
  parseWebsiteConfig,
} from "../lib/crawl-config";
import {
  buildGithubConfig,
  parseGithubConfig,
  MAX_ALLOWED_GITHUB_FILES,
} from "../lib/github-config";
import { buildFolderTreeData } from "../lib/folder-tree";

interface EditSourceModalProps {
  source: SourceResponse;
  onClose: () => void;
  onUpdated: () => void;
}

interface FormValues {
  name: string;
  url?: string;
  mode?: CrawlMode;
  maxPages?: number;
  maxDepth?: number;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  owner?: string;
  repo?: string;
  branch?: string;
  maxFiles?: number;
  folderId?: string;
  autoPublish?: boolean;
  defaultFinEnabled?: boolean;
  defaultCopilotEnabled?: boolean;
}

export function EditSourceModal({
  source,
  onClose,
  onUpdated,
}: EditSourceModalProps) {
  const [form] = Form.useForm<FormValues>();
  const isWebsite = source.connectorKind === "WEBSITE_CRAWL";
  const isGithub = source.connectorKind === "GITHUB";
  const initialConfig = isWebsite
    ? parseWebsiteConfig(source.config)
    : isGithub
      ? parseGithubConfig(source.config)
      : {};
  const [crawlMode, setCrawlMode] = useState<CrawlMode>(
    isWebsite
      ? ((initialConfig as ReturnType<typeof parseWebsiteConfig>).mode ??
          "SINGLE_PAGE")
      : "SINGLE_PAGE",
  );
  const [isSubmitting, setIsSubmitting] = useState(false);

  const { folders, reload: reloadFolders } = useKnowledgeFolders();
  const [newFolderName, setNewFolderName] = useState("");
  const [isCreatingFolder, setIsCreatingFolder] = useState(false);

  const handleCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) return;
    setIsCreatingFolder(true);
    try {
      const parentId = form.getFieldValue("folderId") ?? null;
      const created = await knowledgeFolderService.createFolder({
        parentId,
        name,
      });
      await reloadFolders();
      form.setFieldValue("folderId", created.id);
      setNewFolderName("");
      toast.success(`Folder "${created.name}" created`);
    } catch (err) {
      toast.error(
        err instanceof ApiError ? err.message : "Failed to create folder",
      );
    } finally {
      setIsCreatingFolder(false);
    }
  };

  const handleFinish = async (values: FormValues) => {
    setIsSubmitting(true);
    try {
      await knowledgeSourceService.updateSource(source.id, {
        name: values.name.trim(),
        config: isWebsite
          ? JSON.stringify(buildWebsiteConfig(values))
          : isGithub
            ? JSON.stringify(buildGithubConfig(values))
            : undefined,
        folderId: values.folderId ?? undefined,
        clearFolder: !values.folderId,
        autoPublish: values.autoPublish,
        defaultFinEnabled: values.defaultFinEnabled,
        defaultCopilotEnabled: values.defaultCopilotEnabled,
      });
      toast.success("Source updated");
      onUpdated();
    } catch (err) {
      toast.error(
        err instanceof ApiError ? err.message : "Failed to update source",
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Modal
      title={`Edit "${source.name}"`}
      open
      onCancel={onClose}
      onOk={() => form.submit()}
      confirmLoading={isSubmitting}
      okText="Save"
      width={520}
    >
      <Form
        form={form}
        layout="vertical"
        onFinish={handleFinish}
        initialValues={{
          name: source.name,
          folderId: source.folderId ?? undefined,
          autoPublish: source.autoPublish,
          defaultFinEnabled: source.defaultFinEnabled,
          defaultCopilotEnabled: source.defaultCopilotEnabled,
          ...initialConfig,
        }}
      >
        <Form.Item
          name="name"
          label="Name"
          rules={[
            { required: true, whitespace: true, message: "Enter a name" },
          ]}
        >
          <Input maxLength={150} />
        </Form.Item>

        {isWebsite && (
          <>
            <Form.Item
              name="url"
              label="URL"
              rules={[
                { required: true, type: "url", message: "Enter a valid URL" },
              ]}
            >
              <Input placeholder="https://example.com/docs/" />
            </Form.Item>

            <Form.Item
              name="mode"
              label="Crawl mode"
              rules={[{ required: true }]}
            >
              <Select
                onChange={(v: CrawlMode) => setCrawlMode(v)}
                options={CRAWL_MODE_OPTIONS.map((o) => ({
                  value: o.value,
                  label: o.label,
                }))}
              />
            </Form.Item>

            {crawlMode !== "SINGLE_PAGE" && (
              <>
                <div className="grid grid-cols-2 gap-3">
                  <Form.Item
                    name="maxPages"
                    label="Max pages"
                    rules={[
                      {
                        required: true,
                        type: "number",
                        min: 1,
                        max: MAX_ALLOWED_PAGES,
                      },
                    ]}
                  >
                    <InputNumber
                      className="!w-full"
                      min={1}
                      max={MAX_ALLOWED_PAGES}
                      precision={0}
                    />
                  </Form.Item>
                  {crawlMode === "CRAWL" && (
                    <Form.Item
                      name="maxDepth"
                      label="Max depth"
                      rules={[
                        {
                          required: true,
                          type: "number",
                          min: 0,
                          max: MAX_ALLOWED_DEPTH,
                        },
                      ]}
                    >
                      <InputNumber
                        className="!w-full"
                        min={0}
                        max={MAX_ALLOWED_DEPTH}
                        precision={0}
                      />
                    </Form.Item>
                  )}
                </div>

                <Form.Item
                  name="includePatterns"
                  label="Only crawl URLs containing (optional)"
                >
                  <Select
                    mode="tags"
                    open={false}
                    placeholder="e.g. /docs/ — press Enter to add"
                    tokenSeparators={[","]}
                  />
                </Form.Item>
                <Form.Item
                  name="excludePatterns"
                  label="Skip URLs containing (optional)"
                >
                  <Select
                    mode="tags"
                    open={false}
                    placeholder="e.g. /blog/ — press Enter to add"
                    tokenSeparators={[","]}
                  />
                </Form.Item>
                <Form.Item name="pruneMissing" valuePropName="checked">
                  <Checkbox>
                    Archive pages no longer found on the site on future syncs
                  </Checkbox>
                </Form.Item>
              </>
            )}
          </>
        )}

        {isGithub && (
          <>
            <div className="grid grid-cols-2 gap-3">
              <Form.Item
                name="owner"
                label="Owner"
                rules={[
                  {
                    required: true,
                    whitespace: true,
                    message: "Enter the repo owner",
                  },
                ]}
              >
                <Input placeholder="octocat" />
              </Form.Item>
              <Form.Item
                name="repo"
                label="Repository"
                rules={[
                  {
                    required: true,
                    whitespace: true,
                    message: "Enter the repo name",
                  },
                ]}
              >
                <Input placeholder="hello-world" />
              </Form.Item>
            </div>
            <Form.Item
              name="branch"
              label="Branch"
              rules={[
                { required: true, whitespace: true, message: "Enter a branch" },
              ]}
            >
              <Input placeholder="main" />
            </Form.Item>

            <Form.Item
              name="includePatterns"
              label="Only sync paths containing (optional)"
            >
              <Select
                mode="tags"
                open={false}
                placeholder="e.g. .md — press Enter to add"
                tokenSeparators={[","]}
              />
            </Form.Item>
            <Form.Item
              name="excludePatterns"
              label="Skip paths containing (optional)"
            >
              <Select
                mode="tags"
                open={false}
                placeholder="e.g. /vendor/ — press Enter to add"
                tokenSeparators={[","]}
              />
            </Form.Item>
            <Form.Item name="pruneMissing" valuePropName="checked">
              <Checkbox>
                Archive articles for files no longer found in the repo on future
                syncs
              </Checkbox>
            </Form.Item>

            <Form.Item
              name="maxFiles"
              label="Max files per sync (optional)"
              rules={[
                { type: "number", min: 1, max: MAX_ALLOWED_GITHUB_FILES },
              ]}
            >
              <InputNumber
                className="!w-full"
                min={1}
                max={MAX_ALLOWED_GITHUB_FILES}
                precision={0}
                placeholder={`Up to ${MAX_ALLOWED_GITHUB_FILES}`}
              />
            </Form.Item>
          </>
        )}

        <Form.Item name="folderId" label="Folder">
          <TreeSelect
            allowClear
            showSearch
            treeDefaultExpandAll
            placeholder="No folder (uncategorized)"
            treeData={buildFolderTreeData(folders)}
            treeNodeFilterProp="title"
            popupRender={(menu) => (
              <>
                {menu}
                <Divider style={{ margin: "8px 0" }} />
                <div
                  className="flex gap-2 px-2 pb-2"
                  onKeyDown={(e) => e.stopPropagation()}
                >
                  <Input
                    size="small"
                    placeholder="New folder name"
                    value={newFolderName}
                    onChange={(e) => setNewFolderName(e.target.value)}
                    onPressEnter={handleCreateFolder}
                  />
                  <button
                    type="button"
                    className="flex items-center gap-1 rounded px-2 text-xs text-slate-300 hover:text-white disabled:opacity-40"
                    disabled={!newFolderName.trim() || isCreatingFolder}
                    onClick={handleCreateFolder}
                  >
                    <FolderAddOutlined /> Add
                  </button>
                </div>
              </>
            )}
          />
        </Form.Item>

        {}
        <Form.Item name="autoPublish" valuePropName="checked" className="mb-1">
          <Checkbox>Automatically publish content from this source</Checkbox>
        </Form.Item>
        <div className="-mt-1 mb-4 rounded-lg border border-amber-400/20 bg-amber-400/[0.06] px-3 py-2.5 text-xs text-amber-200/90">
          Content from this source will be published and used to respond to
          customers without manual approval.
        </div>

        <Form.Item
          shouldUpdate={(prev, cur) => prev.autoPublish !== cur.autoPublish}
          className="mb-0"
        >
          {() =>
            form.getFieldValue("autoPublish") ? (
              <div className="mb-4 flex flex-col gap-1 pl-1">
                <Form.Item
                  name="defaultFinEnabled"
                  valuePropName="checked"
                  className="mb-0"
                >
                  <Checkbox>Enable for Fin (AI agent)</Checkbox>
                </Form.Item>
                <Form.Item
                  name="defaultCopilotEnabled"
                  valuePropName="checked"
                  className="mb-0"
                >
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
