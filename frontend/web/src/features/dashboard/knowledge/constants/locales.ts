// B1.5 (knowledge-b1-backend-prep-plan-v0.1.md §6.2) -- danh sách ngôn ngữ
// DUY NHẤT dùng chung cho editor (content-metadata-panel.tsx), filter
// (content-filters.tsx) và mọi màn tạo bản dịch sau này. Backend giữ
// `locale` là String tự do (không enum -- lý do ở tài liệu trên), nên thêm
// ngôn ngữ mới ở đây là đủ, không cần đổi gì phía backend hay component nào
// đang đọc từ hằng số này.
export interface KnowledgeLocaleOption {
  value: string;
  label: string;
}

export const KNOWLEDGE_LOCALES: KnowledgeLocaleOption[] = [
  { value: "vi", label: "Tiếng Việt (vi)" },
  { value: "en", label: "English (en)" },
];
