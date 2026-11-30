const ID = "[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}";
const REFERENCE = new RegExp(`^/api/v1/knowledge/contents/(${ID})/attachments/(${ID})$`, "i");

export function parseKnowledgeAttachmentReference(href: string | undefined) {
  const match = href && REFERENCE.exec(href);
  return match ? { contentId: match[1], assetId: match[2] } : null;
}
