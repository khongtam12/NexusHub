import { HelpCenterCollectionPage } from "@/features/help-center/help-center-collection-page";

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D30 -- route moi cho trang
// mot category (anh 2). `collectionId` la folderId, rieng nhom ao dung chuoi
// co dinh "uncategorized".
//
// Bay da ghi trong ke hoach: URL 2 doan /help/{tenantId}/collections van khop
// route [contentId] va se ra "Article not found". Khong bao gio link toi URL
// do; chap nhan hanh vi nay.
export default async function Page({
  params,
}: {
  params: Promise<{ tenantId: string; collectionId: string }>;
}) {
  const { tenantId, collectionId } = await params;
  return <HelpCenterCollectionPage tenantId={tenantId} collectionSlug={collectionId} />;
}
