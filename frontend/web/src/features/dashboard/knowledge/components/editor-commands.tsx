import type { ICommand, TextAreaTextApi } from "@uiw/react-md-editor/commands";
import { PaperClipOutlined, PictureOutlined, VideoCameraAddOutlined, VideoCameraOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { normalizeVideoUrl } from "@/lib/video-embed";
import type { PendingUploadRegistry } from "../lib/pending-uploads";

const MAX_VIDEO_UPLOAD_BYTES = 200 * 1024 * 1024;

const IMAGE_FOLDER = "knowledges/images";
const VIDEO_FOLDER = "knowledges/videos";
const ATTACHMENT_FOLDER = "knowledges/attachments";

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
        const token = registry.register(file, ATTACHMENT_FOLDER);
        api.replaceSelection(`\n\n[${file.name}](${token})\n\n`);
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
        const token = registry.register(file, IMAGE_FOLDER);
        api.replaceSelection(`\n\n![${file.name}](${token})\n\n`);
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
      input.accept = "video/*";
      input.onchange = () => {
        const file = input.files?.[0];
        if (!file) return;
        if (file.size > MAX_VIDEO_UPLOAD_BYTES) {
          toast.error(`Video exceeds ${MAX_VIDEO_UPLOAD_BYTES / (1024 * 1024)}MB limit`);
          return;
        }
        const token = registry.register(file, VIDEO_FOLDER);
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
