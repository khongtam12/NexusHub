import { useEffect, useMemo, useState } from "react";
import { storageService } from "@/services/storage.service";

const TEMPLATE_FILE_KEY = /^email\/templates\/v2\//;

type TemplateFile = {
    storageKey?: string | null;
    fileUrl?: string | null;
};

/**
 * Template files saved to the private bucket have a key but no URL. This returns the same attachments with
 * a short-lived `fileUrl` filled in for display (preview, editor, file links). Never save the result: the
 * links expire, and the stored template must keep only keys.
 */
export function useEmailTemplateFileLinks<T extends TemplateFile>(attachments: T[] | undefined): T[] {
    const list = useMemo(() => attachments ?? [], [attachments]);
    const keySignature = useMemo(
        () =>
            Array.from(
                new Set(
                    list
                        .filter((a) => !a.fileUrl && a.storageKey && TEMPLATE_FILE_KEY.test(a.storageKey))
                        .map((a) => a.storageKey as string)
                )
            )
                .sort()
                .join("\n"),
        [list]
    );
    const [links, setLinks] = useState<Record<string, string>>({});

    useEffect(() => {
        if (!keySignature) return;
        let active = true;
        storageService
            .getEmailTemplateFileLinks(keySignature.split("\n"))
            .then((result) => {
                if (!active) return;
                setLinks((current) => {
                    const next = { ...current };
                    for (const [key, link] of Object.entries(result)) next[key] = link.url;
                    return next;
                });
            })
            .catch(() => {
                // The file links stay empty; the template itself is unaffected.
            });
        return () => {
            active = false;
        };
    }, [keySignature]);

    return useMemo(
        () =>
            list.map((attachment) =>
                attachment.fileUrl || !attachment.storageKey || !links[attachment.storageKey]
                    ? attachment
                    : { ...attachment, fileUrl: links[attachment.storageKey] }
            ),
        [list, links]
    );
}
