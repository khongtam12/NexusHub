export type PendingEmailAttachment = {
    id: string;
    file: File;
    inline: boolean;
    previewUrl: string;
};

export type UploadedEmailAttachment = {
    id?: string;
    fileName: string;
    mimeType: string;
    fileSize: number;
    storageKey: string;
    fileUrl?: string;
    contentId?: string;
    inline: boolean;
};

export type TemplateAttachment = UploadedEmailAttachment;