import { redirect } from "next/navigation";

interface PageProps {
  searchParams: Promise<{
    folderId?: string;
  }>;
}

// Màn hình mặc định của Knowledge chuyển sang Sources
// (knowledge-feature-plan-v0.2.md §6.1). Bookmark cũ mang `folderId` thể
// hiện ý định "xem nội dung folder này" nên đi vào Content đã lọc sẵn thay
// vì bị ném về Sources (knowledge-f1-navigation-plan-v0.1.md §3 quyết định
// D5/D6).
export default async function KnowledgeIndexPage({ searchParams }: PageProps) {
  const { folderId } = await searchParams;

  if (folderId) {
    redirect(`/dashboard/knowledge/contents?folderId=${encodeURIComponent(folderId)}`);
  }

  redirect("/dashboard/knowledge/sources");
}
