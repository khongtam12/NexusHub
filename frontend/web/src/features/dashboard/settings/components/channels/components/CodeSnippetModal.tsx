"use client";

import React, { useState } from "react";
import { Code, X, Check, Copy, UserCheck, Globe, FileCode } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { useAuthStore } from "@/stores/auth-store";

interface CodeSnippetModalProps {
  snippet: string | null;
  onClose: () => void;
}

export function CodeSnippetModal({ snippet, onClose }: CodeSnippetModalProps) {
  const [activeTab, setActiveTab] = useState<"basic" | "sdk" | "nocode">("basic");
  const [copied, setCopied] = useState(false);
  const user = useAuthStore((state) => state.user);

  const appId = user?.appId || "YOUR_APP_ID";
  if (!snippet) return null;

  // Trích xuất channelId và appId từ snippet hoặc fallback
  const channelIdMatch = snippet.match(/data-channel-id="([^"]+)"/);
  const snippetAppIdMatch = snippet.match(/data-app-id="([^"]+)"/);
  const channelId = channelIdMatch ? channelIdMatch[1] : "";
  const effectiveAppId = snippetAppIdMatch ? snippetAppIdMatch[1] : appId;

  const defaultAppIdSnippet = snippet.includes("data-app-id=") && snippet.includes("data-channel-id=")
    ? snippet
    : `<script src="http://localhost:8080/widget.js" data-app-id="${effectiveAppId}" data-channel-id="${channelId}"></script>`;

  const sdkCode = `// Gọi hàm này sau khi người dùng Đăng nhập thành công trên website của bạn:\nif (window.NexusHub) {\n  window.NexusHub('identify', {\n    name: currentUser.fullName,  // Ví dụ: "Nguyễn Văn A"\n    email: currentUser.email     // Ví dụ: "nguyenvana@gmail.com"\n  });\n}`;

  const currentCopyText =
    activeTab === "basic" ? defaultAppIdSnippet : activeTab === "sdk" ? sdkCode : defaultAppIdSnippet;

  const handleCopy = () => {
    navigator.clipboard.writeText(currentCopyText);
    setCopied(true);
    toast.success("Đã sao chép mã vào bộ nhớ tạm");
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 z-50 animate-in fade-in duration-200">
      <div className="bg-[#14151b] border border-slate-800 rounded-2xl p-6 max-w-xl w-full space-y-4 shadow-2xl text-white">

        {/* Header */}
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <h3 className="font-bold text-sm flex items-center gap-2">
            <Code className="w-4 h-4 text-orange-400" />
            <span>Hướng Dẫn Nhúng Web Widget</span>
          </h3>
          <button
            type="button"
            onClick={onClose}
            className="text-slate-500 hover:text-slate-300 p-1 text-xs cursor-pointer rounded-lg hover:bg-slate-800 transition"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Tab Navigation Buttons */}
        <div className="flex gap-1.5 p-1 bg-slate-900/80 rounded-xl border border-slate-800">
          <button
            type="button"
            onClick={() => setActiveTab("basic")}
            className={`flex-1 py-1.5 px-3 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${activeTab === "basic"
              ? "bg-orange-500 text-white shadow-md"
              : "text-slate-400 hover:text-white hover:bg-slate-800/60"
              }`}
          >
            <FileCode className="w-3.5 h-3.5" />
            <span>1. Mã Nhúng Cơ Bản</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab("sdk")}
            className={`flex-1 py-1.5 px-3 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${activeTab === "sdk"
              ? "bg-orange-500 text-white shadow-md"
              : "text-slate-400 hover:text-white hover:bg-slate-800/60"
              }`}
          >
            <UserCheck className="w-3.5 h-3.5" />
            <span>2. Đồng Bộ Đăng Nhập (SDK)</span>
          </button>

          <button
            type="button"
            onClick={() => setActiveTab("nocode")}
            className={`flex-1 py-1.5 px-3 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${activeTab === "nocode"
              ? "bg-orange-500 text-white shadow-md"
              : "text-slate-400 hover:text-white hover:bg-slate-800/60"
              }`}
          >
            <Globe className="w-3.5 h-3.5" />
            <span>3. WordPress / No-Code</span>
          </button>
        </div>

        {/* Tab Content 1: Basic Script Tag */}
        {activeTab === "basic" && (
          <div className="space-y-3">
            <p className="text-xs text-slate-400 leading-relaxed">
              Sao chép đoạn mã thẻ script dưới đây và dán vào trước thẻ{" "}
              <code className="text-orange-400 font-mono bg-orange-500/10 px-1 py-0.5 rounded">&lt;/head&gt;</code> hoặc{" "}
              <code className="text-orange-400 font-mono bg-orange-500/10 px-1 py-0.5 rounded">&lt;/body&gt;</code> trên trang web của bạn:
            </p>
            <pre className="bg-[#090a0d] p-3.5 rounded-xl text-xs font-mono text-emerald-400 overflow-x-auto border border-slate-800/80 leading-relaxed whitespace-pre-wrap">
              {defaultAppIdSnippet}
            </pre>
          </div>
        )}

        {/* Tab Content 2: JS SDK Identification */}
        {activeTab === "sdk" && (
          <div className="space-y-3">
            <p className="text-xs text-slate-400 leading-relaxed">
              Dành cho Lập trình viên: Gọi hàm này sau khi người dùng bấm <strong className="text-white">Đăng nhập thành công</strong> trên website của bạn để đồng bộ Tên & Email hiển thị lên Widget:
            </p>
            <pre className="bg-[#090a0d] p-3.5 rounded-xl text-xs font-mono text-cyan-400 overflow-x-auto border border-slate-800/80 leading-relaxed whitespace-pre-wrap">
              {sdkCode}
            </pre>
          </div>
        )}

        {/* Tab Content 3: No-Code / WordPress Guide */}
        {activeTab === "nocode" && (
          <div className="space-y-3 bg-[#090a0d] p-4 rounded-xl border border-slate-800 text-xs text-slate-300">
            <h4 className="font-semibold text-orange-400 flex items-center gap-1.5">
              <Globe className="w-4 h-4" />
              <span>Hướng dẫn nhúng cho WordPress / WooCommerce:</span>
            </h4>
            <ol className="list-decimal pl-5 space-y-1.5 text-slate-400 leading-relaxed">
              <li>Vào Dashboard WordPress ➔ Cài đặt Plugin <strong className="text-white">"Insert Headers and Footers"</strong> (hoặc Code Snippets).</li>
              <li>Vào <strong className="text-white">Settings ➔ Insert Headers and Footers</strong>.</li>
              <li>Sao chép mã ở <strong className="text-orange-400">Tab 1 (Mã Nhúng Cơ Bản)</strong> và dán vào mục <strong className="text-white">Scripts in Header</strong>.</li>
              <li>Bấm <strong className="text-white">Save Changes</strong> để hoàn tất.</li>
            </ol>
          </div>
        )}

        {/* Modal Footer Buttons */}
        <div className="flex justify-end gap-2.5 pt-2 border-t border-slate-800/80">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 bg-slate-800 text-xs rounded-xl hover:bg-slate-700 transition cursor-pointer"
          >
            Đóng
          </button>
          {activeTab !== "nocode" && (
            <button
              type="button"
              onClick={handleCopy}
              className="px-4 py-2 bg-orange-500 hover:bg-orange-600 font-semibold text-xs rounded-xl transition flex items-center gap-1.5 shadow-lg shadow-orange-500/20 active:scale-95 cursor-pointer"
            >
              {copied ? <Check className="w-4 h-4" /> : <Copy className="w-4 h-4" />}
              <span>{copied ? "Đã sao chép" : "Sao chép mã"}</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
