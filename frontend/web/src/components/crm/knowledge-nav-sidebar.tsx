"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import {
  App,
  Dropdown,
  Input,
  Modal,
  Skeleton,
  Tree,
  TreeSelect,
  type MenuProps,
  type TreeDataNode,
} from "antd";
import {
  AppstoreOutlined,
  PlusOutlined,
  FolderOutlined,
  MoreOutlined,
  CloudSyncOutlined,
  ReadOutlined,
  BarChartOutlined,
  BulbOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { HELP_CENTER_ICONS, HelpCenterIcon } from "@/components/knowledge/help-center-icon";
import { ApiError } from "@/services/api";
import { usePermissions } from "@/hooks/use-permissions";
import { useKnowledgeFolders } from "@/hooks/use-knowledge-folders";
import {
  knowledgeFolderService,
  type FolderResponse,
} from "@/services/knowledge-folder.service";
import {
  GAP_SUGGESTIONS_CHANGED_EVENT,
  knowledgeGapSuggestionService,
} from "@/services/knowledge-gap-suggestion.service";

function buildTree(folders: FolderResponse[]): TreeDataNode[] {
  const byParent = new Map<string, FolderResponse[]>();
  for (const f of folders) {
    const key = f.parentId ?? "__root__";
    if (!byParent.has(key)) byParent.set(key, []);
    byParent.get(key)!.push(f);
  }
  const sortRows = (rows: FolderResponse[]) =>
    [...rows].sort((a, b) => a.sortOrder - b.sortOrder);

  function toNode(f: FolderResponse): TreeDataNode {
    const children = sortRows(byParent.get(f.id) ?? []).map(toNode);
    return {
      key: f.id,
      title: f.name,
      children: children.length > 0 ? children : undefined,
    };
  }

  return sortRows(byParent.get("__root__") ?? []).map(toNode);
}

function collectSubtreeIds(
  folders: FolderResponse[],
  rootId: string,
): Set<string> {
  const byParent = new Map<string, FolderResponse[]>();
  for (const f of folders) {
    const key = f.parentId ?? "__root__";
    if (!byParent.has(key)) byParent.set(key, []);
    byParent.get(key)!.push(f);
  }
  const result = new Set<string>([rootId]);
  const queue: string[] = [rootId];
  while (queue.length > 0) {
    const current = queue.shift()!;
    for (const child of byParent.get(current) ?? []) {
      if (!result.has(child.id)) {
        result.add(child.id);
        queue.push(child.id);
      }
    }
  }
  return result;
}

interface MoveTreeNode {
  value: string;
  title: string;
  children?: MoveTreeNode[];
}

function buildMoveTreeOptions(
  folders: FolderResponse[],
  excludeIds: Set<string>,
): MoveTreeNode[] {
  const filtered = folders.filter((f) => !excludeIds.has(f.id));
  const byParent = new Map<string, FolderResponse[]>();
  for (const f of filtered) {
    const key = f.parentId ?? "__root__";
    if (!byParent.has(key)) byParent.set(key, []);
    byParent.get(key)!.push(f);
  }
  const sortRows = (rows: FolderResponse[]) =>
    [...rows].sort((a, b) => a.sortOrder - b.sortOrder);

  function toOption(f: FolderResponse): MoveTreeNode {
    const children = sortRows(byParent.get(f.id) ?? []).map(toOption);
    return {
      value: f.id,
      title: f.name,
      children: children.length > 0 ? children : undefined,
    };
  }

  return sortRows(byParent.get("__root__") ?? []).map(toOption);
}

const MOVE_ROOT_VALUE = "__root__";

interface FolderModalState {
  mode: "create" | "rename" | "move" | "appearance";
  folder?: FolderResponse;
  parentId?: string | null;
}

export function KnowledgeNavSidebar() {
  const pathname = usePathname();
  const router = useRouter();
  const searchParams = useSearchParams();
  const activeFolderId = searchParams.get("folderId");
  const { hasPermission } = usePermissions();
  const { modal } = App.useApp();
  const canManageFolders = hasPermission("knowledge:manage_folders");
  const canViewContent =
    hasPermission("knowledge:manage_content") ||
    hasPermission("knowledge:draft_articles") ||
    hasPermission("knowledge:publish_articles");
  const canViewSources =
    canViewContent || hasPermission("knowledge:manage_sources");
  const canViewAnalytics = hasPermission("knowledge:view_analytics");
  const canViewGapSuggestions = hasPermission("knowledge:manage_content");
  const canViewInsights = canViewAnalytics || canViewGapSuggestions;
  const canManageHelpCenter = hasPermission("knowledge:publish_articles");

  const { folders, isLoading, reload: loadFolders } = useKnowledgeFolders();
  const [modalState, setModalState] = useState<FolderModalState | null>(null);
  const [nameInput, setNameInput] = useState("");
  const [moveTargetId, setMoveTargetId] = useState<string | null>(null);
  const [descriptionInput, setDescriptionInput] = useState("");
  const [iconInput, setIconInput] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [newGapCount, setNewGapCount] = useState(0);

  useEffect(() => {
    if (!canViewGapSuggestions) return;
    const load = () =>
      knowledgeGapSuggestionService
        .countSuggestions("NEW")
        .then(setNewGapCount)
        .catch((err) => console.error("Failed to count gap suggestions", err));
    load();
    window.addEventListener(GAP_SUGGESTIONS_CHANGED_EVENT, load);
    return () =>
      window.removeEventListener(GAP_SUGGESTIONS_CHANGED_EVENT, load);
  }, [canViewGapSuggestions]);

  const treeData = useMemo(() => buildTree(folders), [folders]);

  const moveExcludeIds = useMemo(() => {
    if (modalState?.mode === "move" && modalState.folder) {
      return collectSubtreeIds(folders, modalState.folder.id);
    }
    return new Set<string>();
  }, [modalState, folders]);

  const moveTreeData = useMemo(
    () => buildMoveTreeOptions(folders, moveExcludeIds),
    [folders, moveExcludeIds],
  );

  const overviewActive = pathname === "/dashboard/knowledge/sources";
  const externalSourcesActive = pathname.startsWith(
    "/dashboard/knowledge/sources/manage",
  );
  const articlesActive =
    pathname === "/dashboard/knowledge/contents" && !activeFolderId;
  const analyticsActive = pathname === "/dashboard/knowledge/analytics";
  const gapSuggestionsActive =
    pathname === "/dashboard/knowledge/gap-suggestions";
  const helpCenterActive = pathname.startsWith(
    "/dashboard/knowledge/help-center",
  );

  const contentHref = (folderId: string | null) =>
    folderId
      ? `/dashboard/knowledge/contents?folderId=${folderId}`
      : "/dashboard/knowledge/contents";

  const openModal = (state: FolderModalState) => {
    setNameInput(
      state.mode === "rename" && state.folder ? state.folder.name : "",
    );
    setMoveTargetId(
      state.mode === "move" && state.folder
        ? (state.folder.parentId ?? null)
        : null,
    );
    setDescriptionInput(state.mode === "appearance" ? (state.folder?.description ?? "") : "");
    setIconInput(state.mode === "appearance" ? (state.folder?.icon ?? null) : null);
    setModalState(state);
  };

  const closeModal = () => {
    setModalState(null);
    setNameInput("");
    setMoveTargetId(null);
    setDescriptionInput("");
    setIconInput(null);
  };

  const submitModal = async () => {
    if (!modalState) return;
    const trimmedName = nameInput.trim();
    if (
      (modalState.mode === "create" || modalState.mode === "rename") &&
      !trimmedName
    ) {
      toast.error("Please enter a folder name");
      return;
    }
    setIsSaving(true);
    try {
      if (modalState.mode === "create") {
        await knowledgeFolderService.createFolder({
          parentId: modalState.parentId ?? null,
          name: trimmedName,
        });
        toast.success("Folder created");
      } else if (modalState.mode === "rename" && modalState.folder) {
        await knowledgeFolderService.updateFolder(modalState.folder.id, {
          name: trimmedName,
        });
        toast.success("Folder renamed");
      } else if (modalState.mode === "move" && modalState.folder) {
        await knowledgeFolderService.moveFolder(modalState.folder.id, {
          newParentId: moveTargetId,
        });
        toast.success("Folder moved");
      } else if (modalState.mode === "appearance" && modalState.folder) {
        await knowledgeFolderService.updateFolder(modalState.folder.id, {
          description: descriptionInput.trim(),
          icon: iconInput ?? "",
        });
        toast.success("Help Center appearance saved");
      }
      closeModal();
      loadFolders();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Action failed");
    } finally {
      setIsSaving(false);
    }
  };

  const handleDelete = (folder: FolderResponse) => {
    modal.confirm({
      title: `Delete "${folder.name}" and everything inside it?`,
      content:
        "This permanently deletes every sub-folder and draft item inside this folder. This cannot be undone.",
      okText: "Delete all",
      okButtonProps: { danger: true },
      onOk: async () => {
        try {
          const result = await knowledgeFolderService.deleteFolder(
            folder.id,
            true,
          );
          toast.success(
            `Deleted ${result.deletedFolderCount} folder(s) and ${result.deletedContentCount} content item(s)`,
          );
          loadFolders();
        } catch (err) {
          toast.error(
            err instanceof ApiError ? err.message : "Cascade delete failed",
          );
        }
      },
    });
  };

  const [draggingFolderId, setDraggingFolderId] = useState<string | null>(null);
  const [dragOverFolderId, setDragOverFolderId] = useState<string | null>(null);
  const [isOverRootDrop, setIsOverRootDrop] = useState(false);

  const canDropFolderInto = (
    sourceId: string | null,
    targetParentId: string | null,
  ): boolean => {
    if (!canManageFolders || !sourceId) return false;
    const sourceFolder = folders.find((f) => f.id === sourceId);
    if (!sourceFolder) return false;
    if ((sourceFolder.parentId ?? null) === targetParentId) return false;
    if (
      targetParentId &&
      collectSubtreeIds(folders, sourceId).has(targetParentId)
    )
      return false;
    return true;
  };

  const moveFolderToParent = async (
    folderId: string,
    newParentId: string | null,
  ) => {
    if (!canDropFolderInto(folderId, newParentId)) return;
    try {
      await knowledgeFolderService.moveFolder(folderId, { newParentId });
      toast.success(newParentId ? "Folder moved" : "Moved folder to root");
      loadFolders();
    } catch (err) {
      toast.error(
        err instanceof ApiError ? err.message : "Failed to move folder",
      );
    }
  };

  const menuFor = (folder: FolderResponse): MenuProps["items"] => [
    {
      key: "create-sub",
      label: "New sub-folder",
      onClick: () => openModal({ mode: "create", parentId: folder.id }),
    },
    {
      key: "rename",
      label: "Rename",
      onClick: () => openModal({ mode: "rename", folder }),
    },
    {
      key: "move",
      label: "Move",
      onClick: () => openModal({ mode: "move", folder }),
    },
    {
      key: "appearance",
      label: "Help Center appearance",
      onClick: () => openModal({ mode: "appearance", folder }),
    },
    { type: "divider" },
    {
      key: "delete",
      label: "Delete",
      danger: true,
      onClick: () => handleDelete(folder),
    },
  ];

  return (
    <div className="w-60 shrink-0 overflow-y-auto border-r border-white/5 bg-[#0c0d11] p-3">
      {canViewSources && (
        <div className="mb-4 space-y-1">
          <Link
            href="/dashboard/knowledge/sources"
            className={`flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm font-medium ${
              overviewActive
                ? "bg-white/10 text-orange-300"
                : "text-slate-300 hover:bg-white/5 hover:text-white"
            }`}
          >
            <AppstoreOutlined className="text-[14px]" />
            Overview
          </Link>
          {hasPermission("knowledge:manage_sources") && (
            <Link
              href="/dashboard/knowledge/sources/manage"
              className={`flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm font-medium ${
                externalSourcesActive
                  ? "bg-white/10 text-orange-300"
                  : "text-slate-300 hover:bg-white/5 hover:text-white"
              }`}
            >
              <CloudSyncOutlined className="text-[14px]" />
              External sources
            </Link>
          )}
        </div>
      )}

      {canViewContent && (
        <div className="mb-4">
          <div className="px-2 pb-1 text-[10px] font-bold uppercase tracking-wider text-slate-500">
            Content
          </div>

          <div
            className={`mb-2 flex items-center gap-1 rounded-lg px-1 py-1 transition ${
              isOverRootDrop
                ? "bg-orange-500/15 ring-1 ring-dashed ring-orange-400/70"
                : ""
            }`}
            onDragOver={(e) => {
              if (!canDropFolderInto(draggingFolderId, null)) return;
              e.preventDefault();
              e.dataTransfer.dropEffect = "move";
              setIsOverRootDrop(true);
            }}
            onDragLeave={() => setIsOverRootDrop(false)}
            onDrop={(e) => {
              const folderId =
                draggingFolderId || e.dataTransfer.getData("text/plain");
              if (!canDropFolderInto(folderId, null)) return;
              e.preventDefault();
              setDraggingFolderId(null);
              setDragOverFolderId(null);
              setIsOverRootDrop(false);
              void moveFolderToParent(folderId, null);
            }}
          >
            <Link
              href="/dashboard/knowledge/contents"
              className={`flex flex-1 items-center gap-2 rounded-md px-1 py-0.5 text-xs font-semibold ${
                articlesActive
                  ? "text-orange-300"
                  : "text-slate-300 hover:text-white"
              }`}
            >
              <FolderOutlined className="text-[13px]" />
              All content
            </Link>
            {canManageFolders && (
              <button
                type="button"
                onClick={() => openModal({ mode: "create", parentId: null })}
                className="flex h-5 w-5 shrink-0 items-center justify-center rounded text-slate-500 hover:bg-white/10 hover:text-white"
                title="New root folder"
              >
                <PlusOutlined className="text-[10px]" />
              </button>
            )}
          </div>

          {isLoading ? (
            <Skeleton
              active
              paragraph={{ rows: 4 }}
              title={false}
              className="px-1"
            />
          ) : (
            <Tree
              treeData={treeData}
              selectedKeys={activeFolderId ? [activeFolderId] : []}
              onSelect={(keys) => {
                const key = keys[0] as string | undefined;
                if (key) router.push(contentHref(key));
              }}
              titleRender={(node) => {
                const nodeKey = String(node.key);
                const folder = folders.find((f) => f.id === nodeKey);
                const name = node.title as string;
                const isDropTarget = dragOverFolderId === nodeKey;
                const isBeingDragged = draggingFolderId === nodeKey;
                const isSelected = activeFolderId === nodeKey;
                return (
                  <div
                    draggable={canManageFolders && Boolean(folder)}
                    onDragStart={(e) => {
                      if (!canManageFolders || !folder) return;
                      e.stopPropagation();
                      e.dataTransfer.effectAllowed = "move";
                      e.dataTransfer.setData("text/plain", folder.id);
                      setDraggingFolderId(folder.id);
                    }}
                    onDragEnd={() => {
                      setDraggingFolderId(null);
                      setDragOverFolderId(null);
                      setIsOverRootDrop(false);
                    }}
                    onDragOver={(e) => {
                      if (!canDropFolderInto(draggingFolderId, nodeKey)) {
                        if (dragOverFolderId === nodeKey)
                          setDragOverFolderId(null);
                        return;
                      }
                      e.preventDefault();
                      e.stopPropagation();
                      e.dataTransfer.dropEffect = "move";
                      if (dragOverFolderId !== nodeKey)
                        setDragOverFolderId(nodeKey);
                    }}
                    onDragLeave={(e) => {
                      e.stopPropagation();
                      if (dragOverFolderId === nodeKey)
                        setDragOverFolderId(null);
                    }}
                    onDrop={(e) => {
                      const folderId =
                        draggingFolderId ||
                        e.dataTransfer.getData("text/plain");
                      if (!canDropFolderInto(folderId, nodeKey)) return;
                      e.preventDefault();
                      e.stopPropagation();
                      setDraggingFolderId(null);
                      setDragOverFolderId(null);
                      setIsOverRootDrop(false);
                      void moveFolderToParent(folderId, nodeKey);
                    }}
                    className={`flex w-full min-w-0 items-center gap-1.5 rounded-md px-1 py-0.5 transition ${
                      isDropTarget
                        ? "bg-orange-500/20 ring-1 ring-orange-400/80"
                        : isBeingDragged
                          ? "opacity-45"
                          : ""
                    }`}
                  >
                    <FolderOutlined
                      className={`shrink-0 text-[13px] ${isSelected ? "text-orange-300" : "text-slate-400"}`}
                    />
                    <span
                      className={`min-w-0 flex-1 truncate text-sm ${isSelected ? "font-medium text-orange-300" : "text-slate-200"}`}
                      title={name}
                    >
                      {name}
                    </span>
                    {canManageFolders && folder && (
                      <Dropdown
                        menu={{ items: menuFor(folder) }}
                        trigger={["click"]}
                      >
                        <button
                          type="button"
                          onClick={(e) => e.stopPropagation()}
                          className="shrink-0 text-slate-500 hover:text-white"
                        >
                          <MoreOutlined />
                        </button>
                      </Dropdown>
                    )}
                  </div>
                );
              }}
              className="knowledge-folder-tree"
              blockNode
              style={{ background: "transparent" }}
            />
          )}
        </div>
      )}

      {canViewInsights && (
        <div className="mb-4">
          <div className="px-2 pb-1 text-[10px] font-bold uppercase tracking-wider text-slate-500">
            Insights
          </div>
          {canViewAnalytics && (
            <Link
              href="/dashboard/knowledge/analytics"
              className={`flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm font-medium ${
                analyticsActive
                  ? "bg-white/10 text-orange-300"
                  : "text-slate-300 hover:bg-white/5 hover:text-white"
              }`}
            >
              <BarChartOutlined className="text-[14px]" />
              Analytics
            </Link>
          )}
          {canViewGapSuggestions && (
            <Link
              href="/dashboard/knowledge/gap-suggestions"
              className={`flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm font-medium ${
                gapSuggestionsActive
                  ? "bg-white/10 text-orange-300"
                  : "text-slate-300 hover:bg-white/5 hover:text-white"
              }`}
            >
              <BulbOutlined className="text-[14px]" />
              <span className="flex-1">Gap suggestions</span>
              {newGapCount > 0 && (
                <span className="rounded-full bg-orange-500/20 px-1.5 text-[10px] font-semibold text-orange-300">
                  {newGapCount > 99 ? "99+" : newGapCount}
                </span>
              )}
            </Link>
          )}
        </div>
      )}

      {canManageHelpCenter && (
        <Link
          href="/dashboard/knowledge/help-center"
          className={`flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm font-medium ${
            helpCenterActive
              ? "bg-white/10 text-orange-300"
              : "text-slate-300 hover:bg-white/5 hover:text-white"
          }`}
        >
          <ReadOutlined className="text-[14px]" />
          Help Center
        </Link>
      )}

      <Modal
        title={
          modalState?.mode === "create"
            ? "New folder"
            : modalState?.mode === "rename"
              ? "Rename folder"
              : modalState?.mode === "appearance"
                ? "Help Center appearance"
                : "Move folder"
        }
        open={modalState !== null}
        onCancel={closeModal}
        onOk={submitModal}
        confirmLoading={isSaving}
        okButtonProps={{
          disabled:
            modalState?.mode === "move" || modalState?.mode === "appearance"
              ? false
              : !nameInput.trim(),
        }}
      >
        {modalState?.mode === "appearance" ? (
          <div className="space-y-5">
            <p className="text-sm text-[#B5BBC5]">
              How this folder looks as a collection on your Help Center.
            </p>
            <div>
              <label
                htmlFor="folder-description"
                className="mb-1.5 block text-sm font-medium text-[#F5F6F8]"
              >
                Description
              </label>
              <Input.TextArea
                id="folder-description"
                autoSize={{ minRows: 2, maxRows: 4 }}
                maxLength={200}
                showCount
                placeholder="e.g. Invoices, payment methods and plans"
                value={descriptionInput}
                onChange={(e) => setDescriptionInput(e.target.value)}
              />
            </div>
            <div>
              <p className="mb-1.5 text-sm font-medium text-[#F5F6F8]">Icon</p>
              <div
                role="radiogroup"
                aria-label="Icon"
                className="grid grid-cols-6 gap-2 sm:grid-cols-8"
              >
                {HELP_CENTER_ICONS.map(({ key, label }) => {
                  const selected = iconInput === key;
                  return (
                    <button
                      key={key}
                      type="button"
                      role="radio"
                      aria-checked={selected}
                      title={label}
                      aria-label={label}
                      onClick={() => setIconInput(selected ? null : key)}
                      className={`flex aspect-square items-center justify-center rounded-lg border transition ${
                        selected
                          ? "border-orange-500 bg-orange-500/15 text-orange-400"
                          : "border-white/10 text-[#B5BBC5] hover:border-white/25 hover:text-[#F5F6F8]"
                      }`}
                    >
                      <HelpCenterIcon icon={key} className="h-5 w-5" />
                    </button>
                  );
                })}
              </div>
              <p className="mt-2 text-xs text-[#8B93A1]">
                No icon selected shows a folder.
              </p>
            </div>
          </div>
        ) : modalState?.mode === "move" ? (
          <TreeSelect
            style={{ width: "100%" }}
            value={moveTargetId ?? MOVE_ROOT_VALUE}
            treeDefaultExpandAll
            onChange={(value) =>
              setMoveTargetId(
                value === MOVE_ROOT_VALUE ? null : (value as string),
              )
            }
            treeData={[
              { value: MOVE_ROOT_VALUE, title: "Root (no parent)" },
              ...moveTreeData,
            ]}
          />
        ) : (
          <Input
            autoFocus
            maxLength={100}
            placeholder="Folder name"
            value={nameInput}
            onChange={(e) => setNameInput(e.target.value)}
            onPressEnter={submitModal}
          />
        )}
      </Modal>
    </div>
  );
}
