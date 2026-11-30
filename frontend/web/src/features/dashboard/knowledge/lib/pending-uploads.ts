import { knowledgeContentService } from "@/services/knowledge-content.service";

interface PendingUpload {
  file: File;
  kind: "image" | "attachment" | "video";
}

export interface UploadProgress {
  fileName: string;
  index: number;
  total: number;
  percent: number;
}

export class PendingUploadRegistry {
  private uploads = new Map<string, PendingUpload>();

  register(file: File, kind: PendingUpload["kind"]): string {
    const token = URL.createObjectURL(file);
    this.uploads.set(token, { file, kind });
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
    contentId: string,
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
        if (pending.kind === "video") {
          if (!result.includes(`file:${token}`)) throw new Error("Missing video reference");
          const reference = await knowledgeContentService.uploadArticleVideo(contentId, pending.file, report);
          result = result.split(`file:${token}`).join(reference);
        } else {
          const reference = await knowledgeContentService.uploadArticleFile(contentId, pending.kind, pending.file, report);
          result = result.split(token).join(reference);
        }
        this.uploads.delete(token);
        URL.revokeObjectURL(token);
      } catch {
        failed.push(pending.file.name);
      }
    }
    return { body: result, failed };
  }
}
