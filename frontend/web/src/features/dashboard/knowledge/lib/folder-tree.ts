import type { FolderResponse } from "@/services/knowledge-folder.service";

// Giai đoạn E3 (knowledge-w1-master-execution-plan-v1.0.md) -- tách ra từ
// create-source-modal.tsx để edit-source-modal.tsx dùng chung, tránh 1 bản
// sao chép lệch cấu trúc cây (F8, knowledge-f8-source-content-visibility-
// plan-v0.1.md §2).
export interface FolderTreeNode {
  value: string;
  // Giữ title là string thuần -- antd TreeSelect không expose showTreeIcon
  // qua public props, nên node-level icon không có tác dụng ở TreeSelect
  // (khác Tree ở sidebar). String title cũng để showSearch lọc đúng theo tên.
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
