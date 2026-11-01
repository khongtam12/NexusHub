"use client";

import React from "react";
import { FileText, Lightbulb, Plus, Save, Send, Sparkles } from "lucide-react";
import { toast } from "sonner";
import {
  STARTER_PROMPT_TEMPLATE,
  VARIABLE_CHIPS,
} from "./instructions-constants";

interface InstructionsEditorProps {
  instructions: string;
  note: string;
  editable: boolean;
  saving: boolean;
  publishing: boolean;
  isDraft: boolean;
  onChangeInstructions: (val: string) => void;
  onChangeNote: (val: string) => void;
  onSave: () => void;
  onPublish: () => void;
}

export function InstructionsEditor({
  instructions,
  note,
  editable,
  saving,
  publishing,
  isDraft,
  onChangeInstructions,
  onChangeNote,
  onSave,
  onPublish,
}: InstructionsEditorProps) {
  const insertVariable = (varName: string) => {
    onChangeInstructions(`${instructions} ${varName} `);
    toast.info(`Đã chèn biến ${varName}`);
  };

  const applyStarterTemplate = () => {
    if (instructions.trim() && instructions.trim() !== STARTER_PROMPT_TEMPLATE) {
      if (
        !confirm(
          "Hành động này sẽ thay thế nội dung hướng dẫn hiện tại bằng khung mẫu chuẩn. Bạn có chắc chắn muốn tiếp tục?"
        )
      ) {
        return;
      }
    }
    onChangeInstructions(STARTER_PROMPT_TEMPLATE);
    toast.success("Đã áp dụng khung mẫu chỉ dẫn chuẩn.");
  };

  return (
    <section className="rounded-xl border border-[#242A35] bg-[#141820] p-6 space-y-5">
      {/* Header */}
      <div className="flex flex-col gap-3.5 border-b border-[#242A35] pb-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-center gap-3">
          <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#DCE6F2]">
            <FileText className="h-4.5 w-4.5" />
          </span>
          <div>
            <h2 className="text-[15px] font-bold text-[#F5F6F8] tracking-tight">
              2. Chỉ Dẫn Nghiệp Vụ Doanh Nghiệp (System Instructions)
            </h2>
            <p className="mt-0.5 text-xs text-[#8B93A1] leading-relaxed">
              Quy định chi tiết cách AI suy luận, trích dẫn tài liệu, xử lý thiếu dữ liệu và chuyển giao nhân viên
            </p>
          </div>
        </div>

        {editable && (
          <button
            type="button"
            onClick={applyStarterTemplate}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-3 py-1.5 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer self-start sm:self-auto focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            title="Chèn khung chỉ dẫn 5 bước chuẩn"
          >
            <Sparkles className="h-3.5 w-3.5 text-[#DCE6F2]" />
            <span>Chèn khung chuẩn</span>
          </button>
        )}
      </div>

      {/* Variable Chips Insertion Toolbar */}
      {editable && (
        <div className="flex flex-wrap items-center gap-2 bg-[#0B0D12] p-3 rounded-xl border border-[#242A35]">
          <span className="text-xs font-semibold text-[#8B93A1] flex items-center gap-1.5">
            <Lightbulb className="h-3.5 w-3.5 text-amber-400" />
            Biến động:
          </span>
          {VARIABLE_CHIPS.map((chip, idx) => (
            <button
              key={idx}
              type="button"
              onClick={() => insertVariable(chip.label)}
              className="inline-flex items-center gap-1 rounded-lg border border-[#242A35] bg-[#141820] px-2.5 py-1 font-mono text-xs text-[#B5BBC5] transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              title={chip.desc}
            >
              <span>{chip.label}</span>
              <Plus className="h-2.5 w-2.5 text-[#8B93A1]" />
            </button>
          ))}
        </div>
      )}

      {/* Main Prompt Textarea */}
      <div>
        <textarea
          value={instructions}
          disabled={!editable}
          onChange={(e) => onChangeInstructions(e.target.value)}
          rows={16}
          placeholder="Nhập hướng dẫn chi tiết cho Fin AI..."
          className="w-full resize-y rounded-lg border border-[#242A35] bg-[#0B0D12] p-4 font-mono text-xs leading-relaxed text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60"
        />
      </div>

      {/* Audit Note & Footer Actions */}
      <div className="pt-4.5 border-t border-[#242A35] space-y-4">
        <div>
          <label className="block text-xs font-semibold text-[#8B93A1] mb-1.5">
            Ghi chú phiên bản (Audit Note)
          </label>
          <input
            type="text"
            disabled={!editable}
            value={note}
            onChange={(e) => onChangeNote(e.target.value)}
            placeholder="Ví dụ: Cập nhật hướng dẫn ngắn gọn cho kênh Web Widget và thêm bước xác thực đơn hàng..."
            className="w-full rounded-lg border border-[#242A35] bg-[#0B0D12] px-4 py-2.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none transition-colors duration-150 ease-out hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2] disabled:opacity-60"
          />
        </div>

        {editable && (
          <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
            <div className="text-xs text-[#8B93A1]">
              * Lưu nháp để thử nghiệm trong Sandbox. Nhấn{" "}
              <strong className="text-[#F5F6F8]">Phát hành (Publish)</strong> khi sẵn sàng phục vụ khách hàng thật.
            </div>

            <div className="flex items-center gap-2.5">
              <button
                type="button"
                disabled={saving}
                onClick={onSave}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-4 py-2 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
              >
                <Save className="h-3.5 w-3.5" />
                <span>{saving ? "Đang lưu…" : "Lưu Bản Nháp (Draft)"}</span>
              </button>

              {isDraft && (
                <button
                  type="button"
                  disabled={publishing}
                  onClick={onPublish}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 py-2 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
                >
                  <Send className="h-3.5 w-3.5" />
                  <span>{publishing ? "Đang xuất bản…" : "Phát hành (Publish)"}</span>
                </button>
              )}
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
