import type { ICommand, TextAreaTextApi } from "@uiw/react-md-editor/commands";
import { PaperClipOutlined, VideoCameraOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { storageService } from "@/services/storage.service";


export const attachmentCommand: ICommand = {
  name: "attachment",
  keyCommand: "attachment",
  buttonProps: { "aria-label": "Insert attachment", title: "Insert attachment" },
  icon: <PaperClipOutlined />,
  execute: (_state, api: TextAreaTextApi) => {
    const input = document.createElement("input");
    input.type = "file";
    input.onchange = async () => {
      const file = input.files?.[0];
      if (!file) return;
      try {
        const result = await storageService.uploadFile(file, undefined, "knowledges");
        api.replaceSelection(`[${result.fileName}](${result.url})`);
      } catch {
        toast.error("Upload failed");
      }
    };
    input.click();
  },
};

export const videoLinkCommand: ICommand = {
  name: "video-link",
  keyCommand: "video-link",
  buttonProps: { "aria-label": "Insert video link", title: "Insert video link" },
  icon: <VideoCameraOutlined />,
  execute: (_state, api: TextAreaTextApi) => {
    const url = window.prompt("Video URL");
    if (!url) return;
    const label = window.prompt("Video title (optional)", "Video") || "Video";
    api.replaceSelection(`[🎬 ${label}](${url})`);
  },
};
