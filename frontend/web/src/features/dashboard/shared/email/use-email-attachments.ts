import { useCallback, useEffect, useRef, useState } from "react";
import { storageService } from "@/services/storage.service";
import type {
    PendingEmailAttachment,
    UploadedEmailAttachment,
} from "./email-attachment.types";
import { parseHtmlDocument } from "./email-html-utils";
import { validateEmailTemplateFile } from "./email-file-utils";
import { chatUploadMime, isChatImageMime, MAX_CHAT_FILE_BYTES, MAX_CHAT_IMAGE_BYTES } from "@/services/chat-upload-policy";

const PRIVATE_EMAIL_FILES = process.env.NEXT_PUBLIC_CHAT_PRIVATE_ATTACHMENTS_ENABLED === "true";

/** With private attachments the server accepts the chat allowlist (plan decision D4). */
function privateFileProblem(file: File): string | null {
    const mime = chatUploadMime(file);
    if (!mime) {
        return `"${file.name}" is not a supported file type. Images, PDF, Office, text, archives, audio and video files are supported.`;
    }
    const limit = isChatImageMime(mime) ? MAX_CHAT_IMAGE_BYTES : MAX_CHAT_FILE_BYTES;
    return file.size < 1 || file.size > limit
        ? `"${file.name}" must be no larger than ${limit / (1024 * 1024)} MiB.`
        : null;
}

type PrepareResult = {
    htmlBody: string;
    attachments: UploadedEmailAttachment[];
};

type UseEmailAttachmentsOptions = {
    /** Folder for the legacy public upload (feature flag off). */
    uploadFolder?: string;
    /** Private bucket area: files for an email reply or for a template. */
    purpose?: "reply" | "template";
};

export function useEmailAttachments(options: UseEmailAttachmentsOptions = {}) {
    const [attachments, setAttachments] = useState<PendingEmailAttachment[]>([]);
    const [uploading, setUploading] = useState(false);
    const attachmentsRef = useRef<PendingEmailAttachment[]>([]);
    const uploadFolderRef = useRef(options.uploadFolder);
    const purpose = options.purpose ?? "reply";

    useEffect(() => {
        uploadFolderRef.current = options.uploadFolder;
    }, [options.uploadFolder]);

    useEffect(() => {
        attachmentsRef.current = attachments;
    }, [attachments]);

    useEffect(() => {
        return () => {
            attachmentsRef.current.forEach((attachment) => {
                URL.revokeObjectURL(attachment.previewUrl);
            });
        };
    }, []);

    const addPendingImage = useCallback((file: File, id: string) => {
        setAttachments((current) => [
            ...current,
            {
                id,
                file,
                inline: true,
                previewUrl: URL.createObjectURL(file),
            },
        ]);
    }, []);

    const addFiles = useCallback((files: File[]) => {
        const invalid = files
            .map((file) => (PRIVATE_EMAIL_FILES ? privateFileProblem(file) : validateEmailTemplateFile(file)))
            .find((message): message is string => Boolean(message));

        if (invalid) {
            throw new Error(invalid);
        }

        const pendingFiles = files.map((file) => ({
            id: crypto.randomUUID(),
            file,
            inline: false,
            previewUrl: URL.createObjectURL(file),
        }));

        setAttachments((current) => [...current, ...pendingFiles]);
        return pendingFiles.length;
    }, []);

    const removeAttachment = useCallback((id: string) => {
        setAttachments((current) => {
            const item = current.find((attachment) => attachment.id === id);
            if (item) {
                URL.revokeObjectURL(item.previewUrl);
            }

            return current.filter((attachment) => attachment.id !== id);
        });
    }, []);

    const clearAttachments = useCallback(() => {
        setAttachments((current) => {
            current.forEach((attachment) => URL.revokeObjectURL(attachment.previewUrl));
            return [];
        });
    }, []);

    const prepareHtmlAndUploadAttachments = useCallback(
        async (htmlBody: string): Promise<PrepareResult> => {
            setUploading(true);

            try {
                const document = parseHtmlDocument(htmlBody);
                const images = Array.from(
                    document.querySelectorAll("img[data-upload-id]")
                );

                const referencedIds = new Set(
                    images
                        .map((image) => image.getAttribute("data-upload-id"))
                        .filter((id): id is string => Boolean(id))
                );

                const filesToUpload = attachments.filter(
                    (attachment) => !attachment.inline || referencedIds.has(attachment.id)
                );

                const uploaded = await Promise.all(
                    filesToUpload.map(async (attachment) => {
                        const contentId = attachment.inline ? `img-${attachment.id}` : undefined;
                        if (PRIVATE_EMAIL_FILES) {
                            const problem = privateFileProblem(attachment.file);
                            if (problem) throw new Error(problem);
                            const result = await storageService.uploadPrivateEmailFile(attachment.file, purpose);
                            return {
                                attachment,
                                storageKey: result.key,
                                fileUrl: undefined,
                                mimeType: result.mimeType,
                                contentId,
                            };
                        }
                        const result = await storageService.uploadViaPresignedUrl(
                            attachment.file,
                            uploadFolderRef.current
                        );

                        return {
                            attachment,
                            storageKey: result.id,
                            fileUrl: result.url,
                            mimeType: attachment.file.type || "application/octet-stream",
                            contentId,
                        };
                    })
                );

                const uploadedById = new Map(
                    uploaded.map((item) => [item.attachment.id, item])
                );

                images.forEach((image) => {
                    const id = image.getAttribute("data-upload-id");
                    const item = id ? uploadedById.get(id) : undefined;

                    if (!item?.contentId) return;

                    image.setAttribute("src", `cid:${item.contentId}`);
                    image.removeAttribute("data-upload-id");
                });

                return {
                    htmlBody: document.body.innerHTML,
                    attachments: uploaded.map((item) => ({
                        id: item.attachment.id,
                        fileName: item.attachment.file.name,
                        mimeType: item.mimeType,
                        fileSize: item.attachment.file.size,
                        storageKey: item.storageKey,
                        fileUrl: item.fileUrl,
                        contentId: item.contentId,
                        inline: item.attachment.inline,
                    })),
                };
            } finally {
                setUploading(false);
            }
        },
        [attachments, purpose]
    );

    return {
        attachments,
        uploading,
        addPendingImage,
        addFiles,
        removeAttachment,
        clearAttachments,
        prepareHtmlAndUploadAttachments,
    };
}
