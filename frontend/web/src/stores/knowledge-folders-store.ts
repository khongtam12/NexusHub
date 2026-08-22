import { create } from "zustand";
import { knowledgeFolderService, type FolderResponse } from "@/services/knowledge-folder.service";

// Bug thật (2026-08-22): 4 nơi dùng folder list (sidebar, create-source-modal,
// content-metadata-panel, bulk-action-toolbar) trước đây mỗi nơi gọi
// `useKnowledgeFolders()` với `useState` RIÊNG -- tạo folder mới ở modal
// upload không hề cập nhật cây ở sidebar (2 instance state độc lập, không
// nghe nhau). Chuyển sang 1 Zustand store dùng chung (đúng khuôn
// `stores/auth-store.ts`): gọi `reload()` ở BẤT KỲ đâu cũng cập nhật NGAY
// cho mọi component đang subscribe, không cần Context provider bọc riêng.
interface KnowledgeFoldersState {
  folders: FolderResponse[];
  isLoading: boolean;
  hasLoaded: boolean;
  reload: () => Promise<void>;
}

// BFS toàn bộ cây qua listFolders(parentId) đệ quy -- không có endpoint
// "list all" phẳng ở backend (giữ nguyên logic gốc từ use-knowledge-folders.ts).
async function fetchAllFolders(): Promise<FolderResponse[]> {
  const root = await knowledgeFolderService.listFolders(null);
  const all: FolderResponse[] = [...root];
  let frontier = root;
  while (frontier.length > 0) {
    const childrenLists = await Promise.all(frontier.map((f) => knowledgeFolderService.listFolders(f.id)));
    const next = childrenLists.flat();
    all.push(...next);
    frontier = next;
  }
  return all;
}

export const useKnowledgeFoldersStore = create<KnowledgeFoldersState>((set) => ({
  folders: [],
  isLoading: false,
  hasLoaded: false,
  reload: async () => {
    set({ isLoading: true });
    try {
      const folders = await fetchAllFolders();
      set({ folders, isLoading: false, hasLoaded: true });
    } catch {
      set({ isLoading: false, hasLoaded: true });
    }
  },
}));
