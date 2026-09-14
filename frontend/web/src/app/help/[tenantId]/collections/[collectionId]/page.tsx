import { HelpCenterCollectionPage } from "@/features/help-center/help-center-collection-page";

export default async function Page({
  params,
}: {
  params: Promise<{ tenantId: string; collectionId: string }>;
}) {
  const { tenantId, collectionId } = await params;
  return <HelpCenterCollectionPage tenantId={tenantId} collectionSlug={collectionId} />;
}
