"use client";

import { useState, useEffect } from "react";
import { X, Loader2 } from "lucide-react";
import { useAuthStore } from "@/stores/auth-store";
import { channelService } from "@/services/channel.service";
import { toast } from "@/components/ui/toast";
import { conversationService } from "@/services/conversation.service";

interface AddEmailModalProps {
  tenantId: string;
  onClose: () => void;
  onSuccess: () => void;
}

export function AddEmailModal({ tenantId, onClose, onSuccess }: AddEmailModalProps) {
  const user = useAuthStore((s) => s.user);
  const userName = user?.firstName || user?.name || "Tâm";
  const [workspaceName, setWorkspaceName] = useState("NAV");

  const [displayName, setDisplayName] = useState(""); // ← THÊM STATE DISPLAY NAME
  const [emailAddress, setEmailAddress] = useState("");
  const [autoForward, setAutoForward] = useState(true);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [inboxes, setInboxes] = useState<{ id: string; name: string }[]>([]);
  const [selectedInboxId, setSelectedInboxId] = useState("");

  useEffect(() => {
    try {
      const raw = localStorage.getItem("workspaces");
      const activeId = localStorage.getItem("activeWorkspaceId") || tenantId;
      if (raw) {
        const list = JSON.parse(raw);
        const activeWs = list.find((w: any) => w.id === activeId);
        if (activeWs?.name) {
          setWorkspaceName(activeWs.name);
        }
      }
    } catch { }
  }, [tenantId]);
  useEffect(() => {
    conversationService.getInboxesByTenant(tenantId).then(setInboxes);
  }, [tenantId])

  const isValidEmail = emailAddress.trim().length > 3 && emailAddress.includes("@");

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!emailAddress.trim()) {
      toast.error("Vui lòng nhập địa chỉ email");
      return;
    }

    // Nếu không nhập displayName -> Fallback lấy phần trước @
    const finalDisplayName = displayName.trim() || emailAddress.split("@")[0] || "Support";

    setIsSubmitting(true);
    try {
      await channelService.createChannel({
        tenantId,
        channelType: "EMAIL",
        displayName: finalDisplayName,
        targetInboxId: selectedInboxId || undefined,
        config: {
          email: emailAddress.trim(),
          displayName: finalDisplayName,
          autoForward,
          autoReplyEnabled: false,
          markAutoresponderAsSpam: true,
        },
      });

      toast.success("Đã thiết lập email channel thành công!");
      onSuccess();
      onClose();
    } catch {
      toast.error("Không thể kết nối email. Vui lòng thử lại.");
    } finally {
      setIsSubmitting(false);
    }
  };

  // Sender Name hiển thị trên Preview
  const previewSenderName = displayName.trim() || userName;

  return (
    <div className="fixed inset-0 z-50 bg-black/65 backdrop-blur-[2px] flex justify-end animate-in fade-in duration-200 select-none">
      <div className="w-full max-w-[500px] h-full bg-[#181A24] border-l border-[#2E313D] shadow-2xl flex flex-col justify-between p-8 overflow-y-auto animate-in slide-in-from-right duration-300">

        <div>
          <div className="flex items-center justify-between pb-6 border-b border-[#2E313D]/40">
            <h2 className="text-lg font-bold text-white tracking-tight">Add email address</h2>
            <button
              type="button"
              onClick={onClose}
              className="text-[#A1A3AF] hover:text-white p-1 rounded-lg hover:bg-white/5 transition cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          <form onSubmit={handleSubmit} id="add-email-form" className="space-y-6 pt-6">

            {/* Email Address Section */}
            <div className="space-y-2">
              <h3 className="text-sm font-bold text-white tracking-tight">Your email address</h3>
              <p className="text-xs text-[#A1A3AF] leading-relaxed">
                Add the email address you want to use with NexusHub.
              </p>
              <input
                type="email"
                required
                placeholder="support@company.com"
                value={emailAddress}
                onChange={(e) => setEmailAddress(e.target.value)}
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition shadow-inner"
              />
            </div>

            {/* Display Name Section (Optional) */}
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold text-white tracking-tight">Display name</h3>
                <span className="text-[11px] text-[#A1A3AF]">Optional</span>
              </div>
              <p className="text-xs text-[#A1A3AF] leading-relaxed">
                Custom name shown for this channel (e.g. Support Team).
              </p>
              <input
                type="text"
                placeholder="e.g. NexusHub Support"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-[#F48A5B] transition shadow-inner"
              />
            </div>

            {/* Team Inbox Section */}
            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <h3 className="text-sm font-bold text-white tracking-tight">Assign to Team Inbox</h3>
                <span className="text-[11px] text-[#A1A3AF]">Optional</span>
              </div>
              <p className="text-xs text-[#A1A3AF] leading-relaxed">
                Incoming emails will be routed to this inbox.
              </p>
              <select
                value={selectedInboxId}
                onChange={(e) => setSelectedInboxId(e.target.value)}
                className="w-full bg-[#13151E] border border-[#2F3240] rounded-lg px-3.5 py-2.5 text-xs text-white focus:outline-none focus:border-[#F48A5B] transition"
              >
                <option value="">— No inbox assigned —</option>
                {inboxes.map((inbox) => (
                  <option key={inbox.id} value={inbox.id}>{inbox.name}</option>
                ))}
              </select>
            </div>


            {/* Email Preview Box */}
            <div className="rounded-xl border border-[#2E313D] bg-[#13151E] p-4 text-xs space-y-2">
              <div className="flex items-center gap-1.5 mb-3">
                <div className="w-2.5 h-2.5 rounded-full bg-[#353845]" />
                <div className="w-2.5 h-2.5 rounded-full bg-[#353845]" />
                <div className="w-2.5 h-2.5 rounded-full bg-[#353845]" />
              </div>

              <div className="space-y-1 text-[#C4C6D0]">
                <p className="font-mono">
                  <span className="font-semibold text-white">From:</span> {previewSenderName} from {workspaceName} &lt;{emailAddress.trim() || ""}&gt;
                </p>
                <p className="font-mono text-[#8E92A2]">
                  <span className="font-semibold text-[#A1A3AF]">To:</span> Customer Name &lt;customer@email.com&gt;
                </p>
              </div>
            </div>

            {/* Automatically Forward Emails */}
            <div className="pt-2 space-y-3">
              <div className="flex items-center gap-3">
                <button
                  type="button"
                  role="switch"
                  aria-checked={autoForward}
                  onClick={() => setAutoForward(!autoForward)}
                  className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${autoForward ? "bg-[#F48A5B]" : "bg-[#2E313D]"}`}
                >
                  <span className={`pointer-events-none inline-block h-4 w-4 rounded-full bg-white shadow-sm transform transition duration-200 ease-in-out ${autoForward ? "translate-x-4" : "translate-x-0"}`} />
                </button>
                <span className="text-xs font-bold text-white select-none cursor-pointer" onClick={() => setAutoForward(!autoForward)}>
                  Automatically forward emails from this address
                </span>
              </div>
            </div>
          </form>
        </div>

        {/* Bottom Submit Action */}
        <div className="pt-6 border-t border-[#2E313D]/40">
          <button
            type="submit"
            form="add-email-form"
            disabled={!isValidEmail || isSubmitting}
            className={`w-fit px-6 h-9 rounded-full text-xs font-semibold flex items-center justify-center gap-2 transition duration-200 ${isValidEmail
              ? "bg-[#F3F3F3] hover:bg-white text-[#17181E] shadow-sm cursor-pointer"
              : "bg-[#2B2E3A] text-[#757989] cursor-not-allowed"
              }`}
          >
            {isSubmitting && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
            <span>Start setup for this address</span>
          </button>
        </div>

      </div>
    </div>
  );
}
