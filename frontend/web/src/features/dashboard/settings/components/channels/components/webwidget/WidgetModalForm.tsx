"use client";

import React, { useEffect, useState } from "react";
import { Sparkles, X, Upload, Loader2, Inbox, Globe } from "lucide-react";
import { storageService } from "@/services/storage.service";
import { toast } from "@/components/ui/toast";
import { WidgetLivePreview } from "./WidgetLivePreview";
import { normalizeWidgetOrigins } from "./widget-origins";
import { useAuthStore } from "@/stores/auth-store";
import {
  conversationService,
  TeamInboxItem,
} from "@/services/conversation.service";

interface WidgetModalFormProps {
  isOpen: boolean;
  editingChannelId: string | null;
  initialDisplayName: string;
  initialTitle: string;
  initialDomain?: string;
  initialTargetInboxId?: string;
  initialPrimaryColor: string;
  initialLogoUrl: string;
  initialWelcomeMessage: string;
  initialPreChatForm?: PreChatFormMode;
  onClose: () => void;
  onSaveSuccess: (data: {
    displayName: string;
    title: string;
    domain: string;
    targetInboxId: string;
    primaryColor: string;
    logoUrl: string;
    welcomeMessage: string;
    preChatForm: PreChatFormMode;
  }) => Promise<void>;
}

export type PreChatFormMode = "OFF" | "OPTIONAL" | "REQUIRED";

const PRE_CHAT_OPTIONS: {
  value: PreChatFormMode;
  label: string;
  hint: string;
}[] = [
  { value: "OFF", label: "Off", hint: "Do not ask for visitor information." },
  {
    value: "OPTIONAL",
    label: "Optional",
    hint: "Show name and email fields; visitors can skip them.",
  },
  {
    value: "REQUIRED",
    label: "Required",
    hint: "Visitors must enter a valid name and email before sending their first message.",
  },
];

export function WidgetModalForm({
  isOpen,
  editingChannelId,
  initialDisplayName,
  initialTitle,
  initialDomain = "",
  initialTargetInboxId = "",
  initialPrimaryColor,
  initialLogoUrl,
  initialWelcomeMessage,
  initialPreChatForm = "OPTIONAL",
  onClose,
  onSaveSuccess,
}: WidgetModalFormProps) {
  const user = useAuthStore((state) => state.user);
  const tenantId = user?.lastActiveTenantId;
  const [displayName, setDisplayName] = useState(initialDisplayName);
  const [title, setTitle] = useState(initialTitle);
  const [domain, setDomain] = useState(initialDomain);

  const [primaryColor, setPrimaryColor] = useState(initialPrimaryColor);
  const [logoUrl, setLogoUrl] = useState(initialLogoUrl);
  const [logoFile, setLogoFile] = useState<File | null>(null);
  const [welcomeMessage, setWelcomeMessage] = useState(initialWelcomeMessage);
  const [preChatForm, setPreChatForm] =
    useState<PreChatFormMode>(initialPreChatForm);
  const [isSaving, setIsSaving] = useState(false);
  const [targetInboxId, setTargetInboxId] = useState(initialTargetInboxId);
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxItem[]>([]);
  const [errors, setErrors] = useState<{
    displayName?: string;
    title?: string;
    domain?: string;
  }>({});
  useEffect(() => {
    if (tenantId && isOpen) {
      conversationService
        .getInboxesByTenant(tenantId)
        .then((data) => setTeamInboxes(data))
        .catch((err) => console.error("Failed to load Team Inboxes:", err));
    }
  }, [tenantId, isOpen]);
  if (!isOpen) return null;

  const presetColors = [
    "#f97316",
    "#3b82f6",
    "#10b981",
    "#8b5cf6",
    "#ec4899",
    "#6366f1",
  ];

  const handleLogoFileSelect = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    setLogoFile(file);
    setLogoUrl(URL.createObjectURL(file));
  };

  const handleSubmit = async () => {
    const newErrors: { displayName?: string; title?: string; domain?: string } = {};
    const cleanDomain = normalizeWidgetOrigins(domain);
    if (cleanDomain === null) {
      newErrors.domain = "Enter valid HTTP or HTTPS website addresses, separated by commas.";
    } else {
      setDomain(cleanDomain);
    }

    if (!displayName.trim()) {
      newErrors.displayName = "Please enter an internal channel name.";
    }

    if (!title.trim()) {
      newErrors.title = "Please enter a chat window title.";
    }

    if (cleanDomain === null || Object.keys(newErrors).length > 0) {
      setErrors(newErrors);
      toast.warning("Please check the highlighted fields.");
      return;
    }

    setErrors({});
    setIsSaving(true);

    try {
      let finalLogoUrl = logoUrl;

      if (logoFile) {
        const url = await storageService.uploadImageAsset(logoFile, "widget");
        if (!url) {
          throw new Error("Failed to upload logo. Please try again.");
        }
        finalLogoUrl = url;
      }

      await onSaveSuccess({
        displayName,
        title,
        domain: cleanDomain,
        targetInboxId,
        primaryColor,
        logoUrl: finalLogoUrl,
        welcomeMessage,
        preChatForm,
      });

      onClose();
    } catch (err: unknown) {
      console.error("Failed to save channel:", err);
      toast.error(err instanceof Error && err.message ? err.message : "Failed to save channel. Please try again.");
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 z-50 overflow-y-auto animate-in fade-in duration-200">
      <div className="bg-[#14151b] border border-slate-800 rounded-2xl max-w-4xl w-full grid grid-cols-1 md:grid-cols-2 overflow-hidden shadow-2xl">
        {/* Left column: configuration form */}
        <div className="p-6 space-y-4 border-r border-slate-800">
          <div className="flex items-center justify-between border-b border-slate-800 pb-3">
            <h3 className="font-bold text-sm text-white flex items-center gap-2">
              <Sparkles className="w-4 h-4 text-orange-400" />
              <span>
                {editingChannelId
                  ? "Edit Web Widget Channel"
                  : "Create Web Widget Channel"}
              </span>
            </h3>
            <button
              type="button"
              onClick={onClose}
              className="text-slate-500 hover:text-slate-300 p-1 text-xs cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          <div>
            <label className="text-xs text-slate-400 block mb-1 font-medium">
              Internal Channel Name <span className="text-rose-500">*</span>
            </label>
            <input
              type="text"
              placeholder="e.g. Main Storefront Widget"
              value={displayName}
              onChange={(e) => {
                setDisplayName(e.target.value);
                if (errors.displayName)
                  setErrors((prev) => ({ ...prev, displayName: undefined }));
              }}
              className={`w-full bg-[#090a0d] border rounded-xl p-2.5 text-xs text-white outline-none transition ${
                errors.displayName
                  ? "border-rose-500 focus:border-rose-500 ring-1 ring-rose-500/30 bg-rose-500/5"
                  : "border-slate-800 focus:border-orange-500"
              }`}
            />
            {errors.displayName && (
              <p className="text-rose-400 text-[11px] mt-1.5 flex items-center gap-1 font-medium animate-in fade-in duration-150">
                {errors.displayName}
              </p>
            )}
          </div>
          {/* Allowed website domains */}
          <div>
            <label className="text-xs text-slate-400 block mb-1 flex items-center gap-1 font-medium">
              <Globe className="w-3.5 h-3.5 text-orange-400" />
              <span>Allowed website origins (comma-separated) *</span>
            </label>
            <input
              type="text"
              placeholder="https://shop.mycompany.com, http://localhost:3001"
              value={domain}
              onChange={(e) => {
                setDomain(e.target.value);
                if (errors.domain) setErrors((prev) => ({ ...prev, domain: undefined }));
              }}
              onBlur={(e) => {
                const cleanDomain = normalizeWidgetOrigins(e.currentTarget.value);
                if (cleanDomain !== null) setDomain(cleanDomain);
              }}
              aria-invalid={Boolean(errors.domain)}
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-orange-500 font-mono"
            />
            <p className="text-[11px] text-slate-500 mt-1">
              Paste full website URLs and separate them with commas. We keep only the scheme, host, and port.
              This allows all pages on that origin. List www and non-www separately.
            </p>
            {errors.domain && <p className="text-[11px] text-rose-400 mt-1">{errors.domain}</p>}
          </div>
          {/* Target team inbox */}
          <div>
            <label className="text-xs text-slate-400 block mb-1 flex items-center gap-1">
              <Inbox className="w-3.5 h-3.5 text-orange-400" />
              <span>Target Team Inbox</span>
            </label>
            <select
              value={targetInboxId}
              onChange={(e) => setTargetInboxId(e.target.value)}
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-orange-500"
            >
              <option value="">
                -- Default (General / Unassigned Inbox) --
              </option>
              {(Array.isArray(teamInboxes) ? teamInboxes : []).map((inbox) => (
                <option key={inbox.id} value={inbox.id}>
                  {inbox.name}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="text-xs text-slate-400 block mb-1 font-medium">
              Chat Window Title (Visible to visitors){" "}
              <span className="text-rose-500">*</span>
            </label>
            <input
              type="text"
              value={title}
              onChange={(e) => {
                setTitle(e.target.value);
                if (errors.title)
                  setErrors((prev) => ({ ...prev, title: undefined }));
              }}
              className={`w-full bg-[#090a0d] border rounded-xl p-2.5 text-xs text-white outline-none transition ${
                errors.title
                  ? "border-rose-500 focus:border-rose-500 ring-1 ring-rose-500/30 bg-rose-500/5"
                  : "border-slate-800 focus:border-orange-500"
              }`}
            />
            {errors.title && (
              <p className="text-rose-400 text-[11px] mt-1.5 flex items-center gap-1 font-medium animate-in fade-in duration-150">
                {errors.title}
              </p>
            )}
          </div>

          {/* Brand logo upload */}
          <div>
            <label className="text-xs text-slate-400 block mb-1 font-medium">
              Brand Logo
            </label>
            <div className="flex items-center gap-3">
              <label className="flex-1 cursor-pointer bg-[#090a0d] border border-slate-800 hover:border-orange-500/80 rounded-xl p-2.5 text-xs text-slate-300 flex items-center justify-between transition">
                <span className="truncate flex items-center gap-2">
                  <Upload className="w-3.5 h-3.5 text-orange-400 shrink-0" />
                  <span>
                    {logoFile
                      ? `Selected: ${logoFile.name}`
                      : logoUrl
                        ? "Logo uploaded"
                        : "Choose a logo file..."}
                  </span>
                </span>
                <input
                  type="file"
                  accept="image/png,image/jpeg,image/webp,image/gif"
                  disabled={isSaving}
                  onChange={handleLogoFileSelect}
                  className="hidden"
                />
              </label>

              {logoUrl && (
                <div className="flex items-center gap-2">
                  <img
                    src={logoUrl}
                    alt="Logo Preview"
                    className="w-9 h-9 rounded-full object-cover border border-slate-700 shadow-md"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      setLogoUrl("");
                      setLogoFile(null);
                    }}
                    className="text-xs text-rose-400 hover:text-rose-300 p-1 cursor-pointer"
                    title="Remove logo"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
              )}
            </div>
          </div>

          {/* Theme color picker */}
          <div>
            <label className="text-xs text-slate-400 block mb-2 font-medium">
              Theme Color
            </label>
            <div className="flex items-center gap-2.5 mb-2">
              {presetColors.map((c) => (
                <button
                  key={c}
                  type="button"
                  onClick={() => setPrimaryColor(c)}
                  className={`w-7 h-7 rounded-full transition transform hover:scale-110 cursor-pointer ${
                    primaryColor === c
                      ? "ring-2 ring-white scale-110 shadow-lg"
                      : ""
                  }`}
                  style={{ backgroundColor: c }}
                />
              ))}
              <input
                type="color"
                value={primaryColor}
                onChange={(e) => setPrimaryColor(e.target.value)}
                className="w-8 h-8 rounded-lg border-none cursor-pointer bg-transparent"
              />
            </div>
          </div>

          <div>
            <label className="text-xs text-slate-400 block mb-1 font-medium">
              Welcome Message
            </label>
            <textarea
              rows={2}
              value={welcomeMessage}
              onChange={(e) => setWelcomeMessage(e.target.value)}
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-orange-500 transition"
            />
          </div>

          <div>
            <label
              htmlFor="widget-prechat-form"
              className="text-xs text-slate-400 block mb-1 font-medium"
            >
              Pre-Chat Form
            </label>
            <select
              id="widget-prechat-form"
              value={preChatForm}
              onChange={(e) =>
                setPreChatForm(e.target.value as PreChatFormMode)
              }
              className="w-full bg-[#090a0d] border border-slate-800 rounded-xl p-2.5 text-xs text-white outline-none focus:border-orange-500 transition cursor-pointer"
            >
              {PRE_CHAT_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
            <p className="text-[11px] text-slate-500 mt-1">
              {
                PRE_CHAT_OPTIONS.find((option) => option.value === preChatForm)
                  ?.hint
              }
            </p>
          </div>

          <div className="flex justify-end gap-2 pt-3 border-t border-slate-800">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-2 bg-slate-800 text-xs rounded-xl hover:bg-slate-700 text-slate-300 transition cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={handleSubmit}
              disabled={isSaving}
              className="px-5 py-2 bg-orange-500 hover:bg-orange-600 disabled:opacity-50 font-semibold text-xs rounded-xl flex items-center gap-2 shadow-lg shadow-orange-500/20 active:scale-95 transition cursor-pointer"
            >
              {isSaving ? (
                <>
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                  <span>Saving...</span>
                </>
              ) : (
                <span>
                  {editingChannelId ? "Save Changes" : "Create Channel"}
                </span>
              )}
            </button>
          </div>
        </div>

        {/* Right column: live preview */}
        <WidgetLivePreview
          displayName={displayName}
          title={title}
          primaryColor={primaryColor}
          logoUrl={logoUrl}
          welcomeMessage={welcomeMessage}
        />
      </div>
    </div>
  );
}
