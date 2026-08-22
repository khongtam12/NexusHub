"use client";

import { useEffect } from "react";
import { useKnowledgeFoldersStore } from "@/stores/knowledge-folders-store";

// Dùng chung cho KnowledgeNavSidebar, create-source-modal, bulk move picker,
// và folder select trong Content Editor -- nay chỉ là 1 lớp mỏng bọc
// Zustand store dùng chung (`stores/knowledge-folders-store.ts`), giữ
// nguyên API cũ ({folders, isLoading, reload}) nên không cần sửa 4 nơi gọi.
export function useKnowledgeFolders() {
  const { folders, isLoading, hasLoaded, reload } = useKnowledgeFoldersStore();

  useEffect(() => {
    if (!hasLoaded) reload();
  }, [hasLoaded, reload]);

  return { folders, isLoading, reload };
}
