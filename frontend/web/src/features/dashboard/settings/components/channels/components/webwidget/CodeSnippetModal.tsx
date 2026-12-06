"use client";

import React, { useEffect, useState } from "react";
import {
  Code,
  X,
  Check,
  Copy,
  UserCheck,
  Globe,
  FileCode,
  ShieldCheck,
  KeyRound,
  Trash2,
  Loader2,
  Server,
  Monitor,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import { channelService, type WidgetIdentityKeyStatus } from "@/services/channel.service";

interface CodeSnippetModalProps {
  snippet: string | null;
  channelId?: string | null;
  tenantId?: string | null;
  onClose: () => void;
}

type BackendLang = "node" | "python" | "java";

function buildBackendSnippet(lang: BackendLang, tenantId: string, channelId: string): string {
  if (lang === "python") {
    return `# POST /api/my-backend/widget-assertion (FastAPI / Flask / Django)
import base64, hashlib, hmac, json, os, time, uuid

SIGNING_KEY = os.environ["NEXUSHUB_WIDGET_SIGNING_KEY"]
TENANT_ID = "${tenantId}"
ALLOWED_CHANNEL_ID = "${channelId}"

def sign_widget_assertion(guest_id: str, channel_id: str, current_user_id: str) -> str:
    if channel_id != ALLOWED_CHANNEL_ID:
        raise ValueError("Invalid channelId")
    now = int(time.time())
    b64 = lambda obj: base64.urlsafe_b64encode(
        json.dumps(obj, separators=(",", ":")).encode()
    ).rstrip(b"=").decode()
    header = b64({"alg": "HS256", "typ": "JWT"})
    payload = b64({
        "tenantId": TENANT_ID,
        "channelId": channel_id,
        "guestId": guest_id,
        "customerRef": current_user_id,  # From your authenticated session only!
        "purpose": "widget-order-read",
        "iat": now,
        "exp": now + 60,                 # Max 120 seconds
        "jti": str(uuid.uuid4()),        # Single-use token ID
    })
    sig = base64.urlsafe_b64encode(
        hmac.new(SIGNING_KEY.encode(), f"{header}.{payload}".encode(), hashlib.sha256).digest()
    ).rstrip(b"=").decode()
    return f"{header}.{payload}.{sig}"`;
  }

  if (lang === "java") {
    return `// POST /api/my-backend/widget-assertion (Spring Boot)
// Store NEXUSHUB_WIDGET_SIGNING_KEY on your backend server only.
String signingKey = System.getenv("NEXUSHUB_WIDGET_SIGNING_KEY");
String tenantId = "${tenantId}";
String allowedChannelId = "${channelId}";

// 1. Verify your logged-in user session -> customerRef (never trust request body)
// 2. Verify channelId.equals(allowedChannelId)
long now = Instant.now().getEpochSecond();
var enc = Base64.getUrlEncoder().withoutPadding();
String header = enc.encodeToString("{\\"alg\\":\\"HS256\\",\\"typ\\":\\"JWT\\"}".getBytes(UTF_8));
String payload = enc.encodeToString(objectMapper.writeValueAsBytes(Map.of(
    "tenantId", tenantId,
    "channelId", channelId,
    "guestId", guestId,
    "customerRef", currentUserId,
    "purpose", "widget-order-read",
    "iat", now,
    "exp", now + 60,
    "jti", UUID.randomUUID().toString()
)));
Mac mac = Mac.getInstance("HmacSHA256");
mac.init(new SecretKeySpec(signingKey.getBytes(UTF_8), "HmacSHA256"));
String sig = enc.encodeToString(mac.doFinal((header + "." + payload).getBytes(UTF_8)));
return Map.of("assertion", header + "." + payload + "." + sig);`;
  }

  return `// POST /api/my-backend/widget-assertion (Node.js / Express / Next.js)
import crypto from "crypto";

const SIGNING_KEY = process.env.NEXUSHUB_WIDGET_SIGNING_KEY;
const TENANT_ID = "${tenantId}";
const ALLOWED_CHANNEL_ID = "${channelId}";

export async function handleWidgetAssertion(req, res) {
  // 1. Authenticate the user with YOUR website's session/cookie (never trust customerRef from body)
  const currentUser = await getLoggedInUser(req);
  if (!currentUser) return res.status(401).json({ error: "Login required" });

  const { guestId, channelId } = req.body;
  if (!guestId || channelId !== ALLOWED_CHANNEL_ID) {
    return res.status(400).json({ error: "Invalid widget context" });
  }

  // 2. Sign a short-lived (<=120s), single-use HS256 JWT
  const now = Math.floor(Date.now() / 1000);
  const b64 = (obj) => Buffer.from(JSON.stringify(obj)).toString("base64url");
  const header = b64({ alg: "HS256", typ: "JWT" });
  const payload = b64({
    tenantId: TENANT_ID,
    channelId,
    guestId,
    customerRef: String(currentUser.id), // Matches customerRef in your Order/CRM API
    purpose: "widget-order-read",
    iat: now,
    exp: now + 60,
    jti: crypto.randomUUID(),
  });
  const sig = crypto.createHmac("sha256", SIGNING_KEY)
    .update(\`\${header}.\${payload}\`)
    .digest("base64url");

  return res.json({ assertion: \`\${header}.\${payload}.\${sig}\` });
}`;
}

export function CodeSnippetModal({ snippet, channelId, tenantId, onClose }: CodeSnippetModalProps) {
  const [activeTab, setActiveTab] = useState<"basic" | "sdk" | "verify" | "nocode">("basic");
  const [backendLang, setBackendLang] = useState<BackendLang>("node");
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [keyStatus, setKeyStatus] = useState<WidgetIdentityKeyStatus | null>(null);
  const [keyLoading, setKeyLoading] = useState(false);
  const [newSigningKey, setNewSigningKey] = useState<string | null>(null);

  useEffect(() => {
    if (!snippet || !channelId || activeTab !== "verify") return;
    setNewSigningKey(null);
    let cancelled = false;
    setKeyLoading(true);
    channelService
      .getWidgetIdentityKey(channelId)
      .then((data) => {
        if (!cancelled) setKeyStatus(data);
      })
      .catch(() => {
        if (!cancelled) setKeyStatus(null);
      })
      .finally(() => {
        if (!cancelled) setKeyLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [snippet, channelId, activeTab]);

  if (!snippet) return null;

  const resolvedTenantId = tenantId || "<YOUR_TENANT_ID>";
  const resolvedChannelId = channelId || "<YOUR_CHANNEL_ID>";
  const defaultAppIdSnippet = snippet;

  const sdkCode = `// Call after the user signs in on your website to sync display name & email:
if (window.NexusHub) {
  window.NexusHub('identify', {
    name: currentUser.fullName,
    email: currentUser.email
  });
}`;

  const backendCode = buildBackendSnippet(backendLang, resolvedTenantId, resolvedChannelId);

  const frontendVerifyCode = `// Call after login (and on page load when the user is already signed in):
await window.NexusHub('verifyCustomer', async ({ guestId, channelId }) => {
  const res = await fetch('/api/my-backend/widget-assertion', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    credentials: 'include', // Sends your website's login cookie
    body: JSON.stringify({ guestId, channelId })
  });
  if (!res.ok) throw new Error('Website login required');
  return (await res.json()).assertion;
});

// Call BEFORE logout or switching accounts on your website:
await window.NexusHub('logoutCustomer');`;

  const handleCopy = (text: string, id: string) => {
    navigator.clipboard.writeText(text);
    setCopiedId(id);
    toast.success("Copied to clipboard");
    setTimeout(() => setCopiedId((prev) => (prev === id ? null : prev)), 2000);
  };

  const handleRotateKey = async () => {
    if (!channelId) return;
    try {
      setKeyLoading(true);
      const res = await channelService.rotateWidgetIdentityKey(channelId);
      setKeyStatus(res);
      setNewSigningKey(res.signingKey ?? null);
      toast.success("Generated new signing key. Copy it now — it will only be shown once.");
    } catch {
      toast.error("Failed to generate signing key");
    } finally {
      setKeyLoading(false);
    }
  };

  const handleRevokeKey = async () => {
    if (!channelId) return;
    try {
      setKeyLoading(true);
      await channelService.revokeWidgetIdentityKey(channelId);
      setKeyStatus({ enabled: false, keyHint: null, rotatedAt: null });
      setNewSigningKey(null);
      toast.success("Widget identity signing key revoked");
    } catch {
      toast.error("Failed to revoke signing key");
    } finally {
      setKeyLoading(false);
    }
  };

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 z-50 animate-in fade-in duration-200">
      <div className="bg-[#14151b] border border-slate-800 rounded-2xl max-w-3xl w-full max-h-[90vh] flex flex-col shadow-2xl text-white overflow-hidden">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-slate-800 px-6 py-4 shrink-0">
          <div>
            <h3 className="font-semibold text-sm text-white flex items-center gap-2">
              <Code className="w-4 h-4 text-slate-400" />
              <span>Web Widget Setup</span>
            </h3>
            <p className="text-[11px] text-slate-400 mt-0.5">
              Only <span className="text-slate-200 font-medium">Embed</span> is required to go live. Other tabs are optional.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="text-slate-500 hover:text-slate-200 p-1 text-xs cursor-pointer rounded-lg hover:bg-slate-800 transition"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Tab Navigation Buttons */}
        <div className="px-6 pt-4 shrink-0">
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-1 p-1 bg-[#0d0e14] rounded-xl border border-slate-800">
            <button
              type="button"
              onClick={() => setActiveTab("basic")}
              className={`py-1.5 px-2.5 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${
                activeTab === "basic"
                  ? "bg-slate-800 text-white shadow-sm"
                  : "text-slate-400 hover:text-slate-200 hover:bg-slate-800/40"
              }`}
            >
              <FileCode className="w-3.5 h-3.5" />
              <span>Embed</span>
            </button>

            <button
              type="button"
              onClick={() => setActiveTab("sdk")}
              className={`py-1.5 px-2.5 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${
                activeTab === "sdk"
                  ? "bg-slate-800 text-white shadow-sm"
                  : "text-slate-400 hover:text-slate-200 hover:bg-slate-800/40"
              }`}
            >
              <UserCheck className="w-3.5 h-3.5" />
              <span>Identify</span>
            </button>

            <button
              type="button"
              onClick={() => setActiveTab("verify")}
              className={`py-1.5 px-2.5 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${
                activeTab === "verify"
                  ? "bg-slate-800 text-white shadow-sm"
                  : "text-slate-400 hover:text-slate-200 hover:bg-slate-800/40"
              }`}
            >
              <ShieldCheck className="w-3.5 h-3.5" />
              <span>Verify JWT</span>
            </button>

            <button
              type="button"
              onClick={() => setActiveTab("nocode")}
              className={`py-1.5 px-2.5 text-xs rounded-lg font-medium transition cursor-pointer flex items-center justify-center gap-1.5 ${
                activeTab === "nocode"
                  ? "bg-slate-800 text-white shadow-sm"
                  : "text-slate-400 hover:text-slate-200 hover:bg-slate-800/40"
              }`}
            >
              <Globe className="w-3.5 h-3.5" />
              <span>WordPress</span>
            </button>
          </div>
        </div>

        {/* Scrollable Content */}
        <div className="flex-1 overflow-y-auto px-6 py-4 space-y-4">
          {/* Tab Content 1: Basic Script Tag */}
          {activeTab === "basic" && (
            <div className="space-y-3">
              <div className="flex items-center gap-2">
                <span className="px-2 py-0.5 rounded-md text-[10px] font-medium bg-orange-500/15 text-orange-300 border border-orange-500/25">
                  Required
                </span>
                <p className="text-xs text-slate-400">
                  Paste before{" "}
                  <code className="text-slate-200 font-mono bg-slate-800 px-1.5 py-0.5 rounded">&lt;/head&gt;</code> or{" "}
                  <code className="text-slate-200 font-mono bg-slate-800 px-1.5 py-0.5 rounded">&lt;/body&gt;</code> on your website.
                </p>
              </div>
              <pre className="bg-[#090a0d] p-3.5 rounded-xl text-xs font-mono text-slate-200 overflow-x-auto border border-slate-800 leading-relaxed whitespace-pre-wrap">
                {defaultAppIdSnippet}
              </pre>
            </div>
          )}

          {/* Tab Content 2: JS SDK Identification */}
          {activeTab === "sdk" && (
            <div className="space-y-3">
              <div className="flex items-start gap-2">
                <span className="shrink-0 mt-0.5 px-2 py-0.5 rounded-md text-[10px] font-medium bg-slate-800 text-slate-300 border border-slate-700">
                  Optional
                </span>
                <p className="text-xs text-slate-400 leading-relaxed">
                  Call <code className="text-slate-200 font-mono bg-slate-800 px-1.5 py-0.5 rounded">identify</code> after sign-in to sync display name and email to Inbox. Display-only — does not authorize private Fin AI tool lookups.
                </p>
              </div>
              <pre className="bg-[#090a0d] p-3.5 rounded-xl text-xs font-mono text-slate-200 overflow-x-auto border border-slate-800 leading-relaxed whitespace-pre-wrap">
                {sdkCode}
              </pre>
            </div>
          )}

          {/* Tab Content 3: Optional Customer Verification (JWT HS256) */}
          {activeTab === "verify" && (
            <div className="space-y-4">
              <div className="flex items-start gap-2 rounded-xl border border-slate-800 bg-[#0d0e14] px-3.5 py-2.5">
                <span className="shrink-0 mt-0.5 px-2 py-0.5 rounded-md text-[10px] font-medium bg-slate-800 text-slate-300 border border-slate-700">
                  Optional
                </span>
                <p className="text-xs text-slate-400 leading-relaxed">
                  Only required if Fin AI needs to look up <span className="text-slate-200">private customer data</span> (e.g. orders, account tickets) for signed-in users. Standard chat, Knowledge Base, and public tools work without this.
                </p>
              </div>

              {/* Step 1: Signing Key */}
              <div className="rounded-xl border border-slate-800 bg-[#090a0d] p-4 space-y-3">
                <div className="flex items-start justify-between gap-3">
                  <div className="space-y-1">
                    <div className="flex items-center gap-2">
                      <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-slate-800 text-[11px] font-semibold text-slate-300 border border-slate-700">
                        1
                      </span>
                      <h4 className="text-xs font-semibold text-white flex items-center gap-1.5">
                        <KeyRound className="w-3.5 h-3.5 text-slate-400" />
                        <span>Generate HS256 Signing Key (Backend Secret)</span>
                      </h4>
                    </div>
                    <p className="text-[11px] text-slate-400 pl-7">
                      Save this secret in your backend environment as{" "}
                      <code className="text-slate-200 font-mono bg-slate-800 px-1 py-0.5 rounded">NEXUSHUB_WIDGET_SIGNING_KEY</code>. Never expose it in browser code.
                    </p>
                  </div>
                  <span
                    className={`shrink-0 px-2 py-0.5 rounded-full text-[10px] font-medium ${
                      keyStatus?.enabled
                        ? "bg-emerald-500/15 text-emerald-400 border border-emerald-500/30"
                        : "bg-slate-800 text-slate-400 border border-slate-700"
                    }`}
                  >
                    {keyStatus?.enabled ? `Active (${keyStatus.keyHint ?? "configured"})` : "Not configured"}
                  </span>
                </div>

                {newSigningKey && (
                  <div className="ml-7 rounded-lg border border-amber-500/30 bg-amber-500/10 p-3 space-y-2">
                    <div className="text-[11px] font-semibold text-amber-300">
                      Copy this signing key now — it will not be shown again:
                    </div>
                    <div className="flex items-center gap-2">
                      <code className="flex-1 truncate rounded bg-[#090a0d] px-2.5 py-1.5 font-mono text-xs text-slate-200 border border-slate-800">
                        {newSigningKey}
                      </code>
                      <button
                        type="button"
                        onClick={() => handleCopy(newSigningKey, "key")}
                        className="px-2.5 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 text-xs font-medium cursor-pointer shrink-0 border border-slate-700"
                      >
                        {copiedId === "key" ? "Copied" : "Copy key"}
                      </button>
                    </div>
                  </div>
                )}

                <div className="flex items-center gap-2 pl-7">
                  <button
                    type="button"
                    disabled={keyLoading || !channelId}
                    onClick={handleRotateKey}
                    className="px-3 py-1.5 rounded-lg bg-orange-500 hover:bg-orange-600 disabled:opacity-50 text-xs font-medium text-white flex items-center gap-1.5 cursor-pointer transition"
                  >
                    {keyLoading ? (
                      <Loader2 className="w-3.5 h-3.5 animate-spin" />
                    ) : (
                      <KeyRound className="w-3.5 h-3.5" />
                    )}
                    <span>{keyStatus?.enabled ? "Rotate signing key" : "Generate signing key"}</span>
                  </button>
                  {keyStatus?.enabled && (
                    <button
                      type="button"
                      disabled={keyLoading || !channelId}
                      onClick={handleRevokeKey}
                      className="px-3 py-1.5 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 border border-rose-500/20 text-xs font-medium flex items-center gap-1.5 cursor-pointer transition"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                      <span>Revoke</span>
                    </button>
                  )}
                </div>
              </div>

              {/* Step 2: Backend JWT Signing Endpoint */}
              <div className="rounded-xl border border-slate-800 bg-[#090a0d] p-4 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-slate-800 text-[11px] font-semibold text-slate-300 border border-slate-700">
                      2
                    </span>
                    <h4 className="text-xs font-semibold text-white flex items-center gap-1.5">
                      <Server className="w-3.5 h-3.5 text-slate-400" />
                      <span>Create Backend Endpoint to Sign HS256 Assertion</span>
                    </h4>
                  </div>

                  <div className="flex items-center gap-1.5">
                    <div className="flex rounded-lg border border-slate-800 bg-[#14151b] p-0.5 text-[11px]">
                      {(["node", "python", "java"] as const).map((lang) => (
                        <button
                          key={lang}
                          type="button"
                          onClick={() => setBackendLang(lang)}
                          className={`px-2 py-0.5 rounded-md font-medium transition cursor-pointer ${
                            backendLang === lang
                              ? "bg-slate-700 text-white"
                              : "text-slate-400 hover:text-slate-200"
                          }`}
                        >
                          {lang === "node" ? "Node.js" : lang === "python" ? "Python" : "Java"}
                        </button>
                      ))}
                    </div>
                    <button
                      type="button"
                      onClick={() => handleCopy(backendCode, "backend")}
                      className="px-2.5 py-1 rounded-lg border border-slate-700 bg-slate-800 hover:bg-slate-700 text-[11px] font-medium text-slate-200 flex items-center gap-1 cursor-pointer transition"
                    >
                      {copiedId === "backend" ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                      <span>{copiedId === "backend" ? "Copied" : "Copy"}</span>
                    </button>
                  </div>
                </div>

                <div className="ml-7 grid grid-cols-1 sm:grid-cols-2 gap-2 rounded-lg border border-slate-800 bg-[#14151b]/70 p-2.5 text-[11px] text-slate-300">
                  <div>
                    <span className="text-slate-500">Algorithm / Purpose:</span>{" "}
                    <code className="text-slate-200">HS256</code> ·{" "}
                    <code className="text-slate-200">widget-order-read</code>
                  </div>
                  <div>
                    <span className="text-slate-500">TTL / Replay:</span>{" "}
                    <code className="text-slate-200">exp ≤ iat + 120s</code> · unique{" "}
                    <code className="text-slate-200">jti</code>
                  </div>
                  <div className="truncate">
                    <span className="text-slate-500">tenantId:</span>{" "}
                    <code className="text-slate-200">{resolvedTenantId}</code>
                  </div>
                  <div className="truncate">
                    <span className="text-slate-500">channelId:</span>{" "}
                    <code className="text-slate-200">{resolvedChannelId}</code>
                  </div>
                </div>

                <pre className="ml-7 bg-[#0d0e14] p-3.5 rounded-xl text-[11px] font-mono text-slate-200 overflow-x-auto border border-slate-800 leading-relaxed whitespace-pre">
                  {backendCode}
                </pre>
              </div>

              {/* Step 3: Frontend Widget SDK */}
              <div className="rounded-xl border border-slate-800 bg-[#090a0d] p-4 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-slate-800 text-[11px] font-semibold text-slate-300 border border-slate-700">
                      3
                    </span>
                    <h4 className="text-xs font-semibold text-white flex items-center gap-1.5">
                      <Monitor className="w-3.5 h-3.5 text-slate-400" />
                      <span>Call Widget SDK on Your Website Frontend</span>
                    </h4>
                  </div>
                  <button
                    type="button"
                    onClick={() => handleCopy(frontendVerifyCode, "frontend")}
                    className="px-2.5 py-1 rounded-lg border border-slate-700 bg-slate-800 hover:bg-slate-700 text-[11px] font-medium text-slate-200 flex items-center gap-1 cursor-pointer transition"
                  >
                    {copiedId === "frontend" ? <Check className="w-3 h-3 text-emerald-400" /> : <Copy className="w-3 h-3" />}
                    <span>{copiedId === "frontend" ? "Copied" : "Copy"}</span>
                  </button>
                </div>

                <p className="text-[11px] text-slate-400 pl-7">
                  Replace <code className="text-slate-200 font-mono bg-slate-800 px-1 py-0.5 rounded">/api/my-backend/widget-assertion</code> with the route you
                  created in Step 2. Always <code className="text-slate-200 font-mono bg-slate-800 px-1 py-0.5 rounded">await logoutCustomer</code> before signing
                  out or switching accounts.
                </p>

                <pre className="ml-7 bg-[#0d0e14] p-3.5 rounded-xl text-[11px] font-mono text-slate-200 overflow-x-auto border border-slate-800 leading-relaxed whitespace-pre-wrap">
                  {frontendVerifyCode}
                </pre>
              </div>
            </div>
          )}

          {/* Tab Content 4: No-Code / WordPress Guide */}
          {activeTab === "nocode" && (
            <div className="space-y-3">
              <div className="flex items-center gap-2">
                <span className="px-2 py-0.5 rounded-md text-[10px] font-medium bg-slate-800 text-slate-300 border border-slate-700">
                  Guide
                </span>
                <p className="text-xs text-slate-400">
                  Alternative setup if your website runs on WordPress or WooCommerce.
                </p>
              </div>
              <div className="space-y-3 bg-[#090a0d] p-4 rounded-xl border border-slate-800 text-xs text-slate-300">
                <h4 className="font-semibold text-white flex items-center gap-1.5">
                  <Globe className="w-4 h-4 text-slate-400" />
                  <span>WordPress / WooCommerce Setup</span>
                </h4>
                <ol className="list-decimal pl-5 space-y-1.5 text-slate-400 leading-relaxed">
                  <li>
                    Open WordPress Dashboard and install{" "}
                    <strong className="text-slate-200">&quot;Insert Headers and Footers&quot;</strong> (or Code Snippets).
                  </li>
                  <li>
                    Navigate to <strong className="text-slate-200">Settings &rarr; Insert Headers and Footers</strong>.
                  </li>
                  <li>
                    Copy the snippet from the <strong className="text-slate-200">Embed</strong> tab into{" "}
                    <strong className="text-slate-200">Scripts in Header</strong>.
                  </li>
                  <li>
                    Click <strong className="text-slate-200">Save Changes</strong>.
                  </li>
                </ol>
              </div>
            </div>
          )}
        </div>

        {/* Modal Footer Buttons */}
        <div className="flex justify-end gap-2.5 px-6 py-3.5 border-t border-slate-800/80 shrink-0 bg-[#14151b]">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 bg-slate-800 text-slate-200 text-xs rounded-xl hover:bg-slate-700 transition cursor-pointer"
          >
            Close
          </button>
          {(activeTab === "basic" || activeTab === "sdk") && (
            <button
              type="button"
              onClick={() => handleCopy(activeTab === "basic" ? defaultAppIdSnippet : sdkCode, "footer")}
              className="px-4 py-2 bg-orange-500 hover:bg-orange-600 text-white font-semibold text-xs rounded-xl transition flex items-center gap-1.5 cursor-pointer"
            >
              {copiedId === "footer" ? <Check className="w-4 h-4" /> : <Copy className="w-4 h-4" />}
              <span>{copiedId === "footer" ? "Copied" : "Copy snippet"}</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
