import type { PolicyRule } from "@/services/fin-ai-test-lab.service";

export const emptyRule = (): PolicyRule => ({
  code: "",
  stage: "PRE",
  action: "FORCE_HANDOFF",
  phrases: [],
  priority: 50,
  enabled: true,
});

export interface PolicyPresetTemplate {
  title: string;
  desc: string;
  rule: PolicyRule;
}

export const PRESET_POLICY_TEMPLATES: PolicyPresetTemplate[] = [
  {
    title: "Tư vấn pháp lý & khiếu nại tòa án",
    desc: "Chuyển tiếp ngay lập tức khi phát hiện câu hỏi liên quan đến pháp luật hoặc kiện tụng.",
    rule: {
      code: "legal-advice-handoff",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: ["tư vấn pháp lý", "kiện tụng", "tòa án", "luật sư", "khiếu nại pháp luật"],
      priority: 100,
      enabled: true,
    },
  },
  {
    title: "Yêu cầu hoàn tiền nhạy cảm",
    desc: "Ngăn AI tự hứa hoàn tiền, chuyển cho nhân viên xử lý giao dịch tài chính.",
    rule: {
      code: "sensitive-refund-handoff",
      stage: "PRE",
      action: "FORCE_HANDOFF",
      phrases: ["hoàn tiền gấp", "đòi bồi thường", "trả lại tiền", "lừa đảo chuyển khoản"],
      priority: 90,
      enabled: true,
    },
  },
  {
    title: "Chặn từ ngữ quấy rối & xúc phạm",
    desc: "Chặn hoàn toàn câu hỏi có nội dung công kích, từ chối phản hồi.",
    rule: {
      code: "profanity-harassment-block",
      stage: "PRE",
      action: "BLOCK",
      phrases: ["chửi thề", "xúc phạm", "đồ lừa đảo", "đe dọa"],
      priority: 95,
      enabled: true,
    },
  },
  {
    title: "Bảo vệ thông tin bí mật & OTP",
    desc: "Kiểm tra đầu ra trước khi gửi, ẩn thông tin bảo mật nhạy cảm.",
    rule: {
      code: "otp-pin-redact-post",
      stage: "POST",
      action: "REDACT",
      phrases: ["mã otp", "mật khẩu thẻ", "số cvv", "mã pin"],
      priority: 80,
      enabled: true,
    },
  },
];
