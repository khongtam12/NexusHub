export function formatBytes(bytes: number): string {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function fileIcon(contentType: string): string {
    if (contentType.startsWith("image/")) return "🖼️";
    if (contentType === "application/pdf") return "📄";
    if (contentType.includes("word")) return "📝";
    if (contentType.includes("sheet") || contentType.includes("excel")) return "📊";
    return "📎";
}

export function validateEmailTemplateFile(file: File): string | null {
    const maxFileSize = 25 * 1024 * 1024;

    if (file.size > maxFileSize) {
        return `${file.name} exceeds the 25MB limit.`;
    }

    return null;
}