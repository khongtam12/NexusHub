import type { ICommand, TextAreaTextApi } from "@uiw/react-md-editor/commands";
import { PaperClipOutlined, VideoCameraOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { storageService } from "@/services/storage.service";

// F4 (knowledge-f4-editor-plan-v0.1.md §4.1/F4.5) -- đúng 2 lệnh còn thiếu
// khỏi bộ toolbar mặc định của @uiw/react-md-editor (6 lệnh còn lại --
// ảnh/bảng/trích dẫn/divider/code/danh sách -- đã render sẵn, xem đính
// chính §1.1 tài liệu trên). Cả 2 chèn Markdown link thường (D8/D9), không
// phát minh cú pháp mới -- chunker.py (ai-service) không xử lý đặc biệt
// bất kỳ cú pháp Markdown nào nên link thường an toàn tuyệt đối.

// execute() của thư viện chạy đồng bộ, nhưng upload là bất đồng bộ -- gọi
// api.replaceSelection() trong callback promise vẫn hợp lệ vì `api` chỉ là
// một wrapper quanh node <textarea> DOM, không hết hạn giữa các lần render.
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
