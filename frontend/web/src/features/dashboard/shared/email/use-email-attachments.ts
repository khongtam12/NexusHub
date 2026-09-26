import { useCallback, useEffect, useRef, useState } from "react";
import { storageService } from "@/services/storage.service";
import type {
    PendingEmailAttachment,
    UploadedEmailAttachment,
} from "./email-attachment.types";
import { parseHtmlDocument } from "./email-html-utils";
import { validateEmailTemplateFile } from "./email-file-utils";

type PrepareResult = {
    htmlBody: string;
    attachments: UploadedEmailAttachment[];
};

type UseEmailAttachmentsOptions = {
    uploadFolder?: string;
};

export function useEmailAttachments(options: UseEmailAttachmentsOptions = {}) {
    const [attachments, setAttachments] = useState<PendingEmailAttachment[]>([]);
    const [uploading, setUploading] = useState(false);
    const attachmentsRef = useRef<PendingEmailAttachment[]>([]);
    const uploadFolderRef = useRef(options.uploadFolder);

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
            .map(validateEmailTemplateFile)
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
                        const result = await storageService.uploadViaPresignedUrl(
                            attachment.file,
                            uploadFolderRef.current
                        );

                        return {
                            attachment,
                            storageKey: result.id,
                            fileUrl: result.url,
                            contentId: attachment.inline ? `img-${attachment.id}` : undefined,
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
                        mimeType:
                            item.attachment.file.type || "application/octet-stream",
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
        [attachments]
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
