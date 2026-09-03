import type { FolderResponse } from "@/services/knowledge-folder.service";

export interface FolderTreeNode {
  value: string;
  title: string;
  children?: FolderTreeNode[];
}

export function buildFolderTreeData(folders: FolderResponse[]): FolderTreeNode[] {
  const byParent = new Map<string, FolderResponse[]>();
  for (const f of folders) {
    const key = f.parentId ?? "__root__";
    if (!byParent.has(key)) byParent.set(key, []);
    byParent.get(key)!.push(f);
  }
  const sortRows = (rows: FolderResponse[]) => [...rows].sort((a, b) => a.sortOrder - b.sortOrder);

  function toNode(f: FolderResponse): FolderTreeNode {
    const children = sortRows(byParent.get(f.id) ?? []).map(toNode);
    return {
      value: f.id,
      title: f.name,
      children: children.length > 0 ? children : undefined,
    };
  }

  return sortRows(byParent.get("__root__") ?? []).map(toNode);
}
