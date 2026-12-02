import { knowledgeContentService, type AuthorityLevel, type ContentResponse, type ContentType } from "@/services/knowledge-content.service";

// F3 (knowledge-f3-unified-new-content-plan-v0.1.md §4.3) -- "vào thẳng
// editor" đọc sát nghĩa là không còn màn hình trung gian nào giữa chọn loại
// và trình soạn thảo. Tiêu đề mặc định "Untitled", sửa ngay trong ô tiêu đề
// đã có sẵn ở đầu editor. Dùng chung cho cả bộ chọn "+ New content"
// (new-content-entry-modal.tsx) và CTA "Add article" ở trang Sources
// (sources-page.tsx) -- cùng một hành động phải cho cùng cảm giác bất kể
// bấm từ đâu (D3).
export async function createUntitledContent(
  type: ContentType, folderId: string | null, authorityLevel: AuthorityLevel,
): Promise<ContentResponse> {
  return knowledgeContentService.createContent({
    folderId: folderId ?? undefined,
    type,
    title: "Untitled",
    body: "",
    authorityLevel,
  });
}
