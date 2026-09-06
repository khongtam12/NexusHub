import { storageService } from "@/services/storage.service";

interface PendingUpload {
  file: File;
  folder: string;
}

export interface UploadProgress {
  fileName: string;
  index: number;
  total: number;
  percent: number;
}

export class PendingUploadRegistry {
  private uploads = new Map<string, PendingUpload>();

  register(file: File, folder: string): string {
    const token = URL.createObjectURL(file);
    this.uploads.set(token, { file, folder });
    return token;
  }

  clear(): void {
    for (const token of this.uploads.keys()) {
      URL.revokeObjectURL(token);
    }
    this.uploads.clear();
  }

  async resolve(
    body: string,
    onProgress?: (progress: UploadProgress) => void
  ): Promise<{ body: string; failed: string[] }> {
    let result = body;
    const failed: string[] = [];
    const targets = [...this.uploads.entries()].filter(([token]) => result.includes(token));
    let index = 0;
    for (const [token, pending] of targets) {
      index++;
      const position = index;
      const report = (percent: number) =>
        onProgress?.({ fileName: pending.file.name, index: position, total: targets.length, percent });
      report(0);
      try {
        const uploaded = await storageService.uploadViaPresignedUrl(pending.file, pending.folder, report);
        result = result.split(token).join(uploaded.url);
        this.uploads.delete(token);
        URL.revokeObjectURL(token);
      } catch {
        failed.push(pending.file.name);
      }
    }
    return { body: result, failed };
  }
}
