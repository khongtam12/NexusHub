import { redirect } from "next/navigation";

interface PageProps {
  searchParams: Promise<{
    folderId?: string;
  }>;
}

export default async function KnowledgeIndexPage({ searchParams }: PageProps) {
  const { folderId } = await searchParams;

  if (folderId) {
    redirect(
      `/dashboard/knowledge/contents?folderId=${encodeURIComponent(folderId)}`,
    );
  }

  redirect("/dashboard/knowledge/contents");
}
