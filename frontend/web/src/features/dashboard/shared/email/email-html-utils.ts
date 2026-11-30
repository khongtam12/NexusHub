export function getPlainTextFromHtml(html: string): string {
    if (!html) return "";

    const document = new DOMParser().parseFromString(html, "text/html");
    return document.body.textContent?.trim() ?? "";
}

export function parseHtmlDocument(html: string): Document {
    return new DOMParser().parseFromString(html || "", "text/html");
}

type HtmlAttachment = {
    fileUrl?: string | null;
    storageKey?: string | null;
    contentId?: string | null;
};

const getAttachmentUrl = (attachment: HtmlAttachment, s3BaseUrl?: string) => {
    if (attachment.fileUrl) return attachment.fileUrl;
    if (!attachment.storageKey || !s3BaseUrl) return "";
    // Private files are not on the public bucket; they get a signed fileUrl once one is loaded.
    if (/^(?:chat\/attachments|email\/(?:attachments|outbound|templates))\/v2\//.test(attachment.storageKey)) return "";

    return `${s3BaseUrl.replace(/\/$/, "")}/${attachment.storageKey.replace(/^\//, "")}`;
};

export function hydrateCidImagesForEditor(
    html: string,
    attachments: HtmlAttachment[] = [],
    s3BaseUrl = process.env.NEXT_PUBLIC_S3_BASE_URL
): string {
    if (!html) return "";

    const document = parseHtmlDocument(html);
    const cidUrlMap = new Map<string, string>();

    attachments.forEach((attachment) => {
        const contentId = attachment.contentId?.replace(/^<|>$/g, "");
        const url = getAttachmentUrl(attachment, s3BaseUrl);

        if (contentId && url) {
            cidUrlMap.set(contentId, url);
        }
    });

    document.querySelectorAll("img[src^='cid:']").forEach((image) => {
        const cid = image.getAttribute("src")?.replace(/^cid:/, "");
        const url = cid ? cidUrlMap.get(cid) : undefined;

        if (!cid || !url) return;

        image.setAttribute("src", url);
        image.setAttribute("data-content-id", cid);
    });

    return document.body.innerHTML;
}

export function persistEditorImagesAsCid(html: string): string {
    if (!html) return "";

    const document = parseHtmlDocument(html);

    document.querySelectorAll("img[data-content-id]").forEach((image) => {
        const contentId = image.getAttribute("data-content-id");
        if (!contentId) return;

        image.setAttribute("src", `cid:${contentId}`);
        image.removeAttribute("data-content-id");
    });

    return document.body.innerHTML;
}
