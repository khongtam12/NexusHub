import type { ICommand, TextAreaTextApi } from "@uiw/react-md-editor/commands";
import { PaperClipOutlined, PictureOutlined, VideoCameraAddOutlined, VideoCameraOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { normalizeVideoUrl } from "@/lib/video-embed";
import type { PendingUploadRegistry } from "../lib/pending-uploads";

const MAX_VIDEO_UPLOAD_BYTES = 200 * 1024 * 1024;

const MAX_IMAGE_UPLOAD_BYTES = 5 * 1024 * 1024;
const MAX_ATTACHMENT_UPLOAD_BYTES = 5 * 1024 * 1024;
// Same list as knowledge-service FileTypeSniffer: files that run code when opened, refused because
// attachments are served publicly on the Help Center.
const BLOCKED_ATTACHMENT_EXTENSIONS = new Set([
  "exe", "msi", "bat", "cmd", "com", "scr", "ps1", "sh", "js", "vbs", "jar", "apk", "dll",
  "html", "htm", "svg", "xml", "hta",
]);

function attachmentExtension(fileName: string): string {
  const name = fileName.replace(/[.\s]+$/, "");
  const dot = name.lastIndexOf(".");
  return dot >= 0 && dot < name.length - 1 ? name.slice(dot + 1).toLowerCase() : "";
}

export function createAttachmentCommand(registry: PendingUploadRegistry): ICommand {
  return {
    name: "attachment",
    keyCommand: "attachment",
    buttonProps: { "aria-label": "Insert attachment", title: "Insert attachment" },
    icon: <PaperClipOutlined />,
    execute: (_state, api: TextAreaTextApi) => {
      const input = document.createElement("input");
      input.type = "file";
      input.onchange = () => {
        const file = input.files?.[0];
        if (!file) return;
        if (file.size === 0 || file.size > MAX_ATTACHMENT_UPLOAD_BYTES) {
          toast.error("Choose a non-empty attachment up to 5 MiB");
          return;
        }
        if (BLOCKED_ATTACHMENT_EXTENSIONS.has(attachmentExtension(file.name))) {
          toast.error("This file type cannot be attached because it could run code when opened");
          return;
        }
        const token = registry.register(file, "attachment");
        const label = file.name.replace(/[\[\]\r\n]/g, "_");
        api.replaceSelection(`\n\n[${label}](${token})\n\n`);
      };
      input.click();
    },
  };
}

export function createImageCommand(registry: PendingUploadRegistry): ICommand {
  return {
    name: "image",
    keyCommand: "image",
    buttonProps: { "aria-label": "Insert image", title: "Insert image" },
    icon: <PictureOutlined />,
    execute: (_state, api: TextAreaTextApi) => {
      const input = document.createElement("input");
      input.type = "file";
      input.accept = "image/png,image/jpeg,image/gif,image/webp";
      input.onchange = () => {
        const file = input.files?.[0];
        if (!file) return;
        if (file.size > MAX_IMAGE_UPLOAD_BYTES) {
          toast.error("Image exceeds 5 MiB limit");
          return;
        }
        const token = registry.register(file, "image");
        const label = file.name.replace(/[\[\]\r\n]/g, "_");
        api.replaceSelection(`\n\n![${label}](${token})\n\n`);
      };
      input.click();
    },
  };
}

export function createVideoUploadCommand(registry: PendingUploadRegistry): ICommand {
  return {
    name: "video-upload",
    keyCommand: "video-upload",
    buttonProps: { "aria-label": "Upload video", title: "Upload video" },
    icon: <VideoCameraAddOutlined />,
    execute: (_state, api: TextAreaTextApi) => {
      const input = document.createElement("input");
      input.type = "file";
      input.accept = ".mp4,video/mp4";
      input.onchange = () => {
        const file = input.files?.[0];
        if (!file) return;
        if (!/\.mp4$/i.test(file.name) && file.type !== "video/mp4") {
          toast.error("Please choose an MP4 video.");
          return;
        }
        if (file.size > MAX_VIDEO_UPLOAD_BYTES) {
          toast.error(`Video exceeds ${MAX_VIDEO_UPLOAD_BYTES / (1024 * 1024)}MB limit`);
          return;
        }
        const token = registry.register(file, "video");
        api.replaceSelection(`\n\n\`\`\`video\nfile:${token}\n\`\`\`\n\n`);
      };
      input.click();
    },
  };
}

export const videoLinkCommand: ICommand = {
  name: "video-link",
  keyCommand: "video-link",
  buttonProps: { "aria-label": "Insert video link", title: "Insert video link" },
  icon: <VideoCameraOutlined />,
  execute: (_state, api: TextAreaTextApi) => {
    const url = window.prompt("Video URL");
    if (!url) return;
    const normalized = normalizeVideoUrl(url);
    if (normalized) {
      api.replaceSelection(`\n\n\`\`\`video\n${normalized}\n\`\`\`\n\n`);
      return;
    }
    const label = window.prompt("Video title (optional)", "Video") || "Video";
    api.replaceSelection(`[🎬 ${label}](${url})`);
  },
};
