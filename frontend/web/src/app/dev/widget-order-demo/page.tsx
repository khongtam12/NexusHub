"use client";

import { useEffect, useState } from "react";
import { notFound } from "next/navigation";

declare global {
  interface Window {
    NexusHub?: (command: string, data?: unknown) => Promise<unknown> | void;
  }
}

export default function DevWidgetOrderDemoPage() {
  if (process.env.NODE_ENV !== "development") {
    notFound();
  }

  const [apiBaseUrl, setApiBaseUrl] = useState("http://localhost:8080/api/v1");
  const [tenantId, setTenantId] = useState("");
  const [channelId, setChannelId] = useState("");
  const [signingKey, setSigningKey] = useState("");
  const [customerRef, setCustomerRef] = useState("shopper1");
  const [widgetLoaded, setWidgetLoaded] = useState(false);
  const [status, setStatus] = useState<string>("Enter channel details and load the widget.");

  useEffect(() => {
    return () => {
      document.getElementById("nexushub-dev-demo-script")?.remove();
    };
  }, []);

  const handleLoadWidget = () => {
    if (!tenantId.trim() || !channelId.trim()) {
      setStatus("Please provide both Tenant ID and Channel ID.");
      return;
    }
    document.getElementById("nexushub-dev-demo-script")?.remove();
    const script = document.createElement("script");
    script.id = "nexushub-dev-demo-script";
    script.src = "/widget.js";
    script.setAttribute("data-app-id", tenantId.trim());
    script.setAttribute("data-channel-id", channelId.trim());
    script.setAttribute("data-api-base-url", apiBaseUrl.trim());
    script.onload = () => {
      setWidgetLoaded(true);
      setStatus("Widget loaded! Open the chat bubble at the bottom-right corner.");
    };
    script.onerror = () => setStatus("Failed to load /widget.js.");
    document.body.appendChild(script);
  };

  const handleVerifyCustomer = async () => {
    if (!window.NexusHub) {
      setStatus("Load the widget first.");
      return;
    }
    if (!signingKey.trim() || signingKey.trim().length < 32) {
      setStatus("Paste the HS256 Signing Key generated in Settings > Web Widget > Customer Verification.");
      return;
    }
    try {
      setStatus(`Verifying customer '${customerRef}'...`);
      await window.NexusHub("verifyCustomer", async ({ guestId, channelId: chId }: { guestId: string; channelId: string }) => {
        const res = await fetch("/api/dev/widget-assertion", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            tenantId: tenantId.trim(),
            channelId: chId,
            guestId,
            customerRef: customerRef.trim(),
            signingKey: signingKey.trim(),
          }),
        });
        if (!res.ok) {
          const err = await res.json().catch(() => ({}));
          throw new Error(err.error || "Failed to mint dev assertion");
        }
        const data = (await res.json()) as { assertion: string };
        return data.assertion;
      });
      setStatus(`Verified as '${customerRef}'! Try asking Fin: "Where is order A02?" or "What was my latest order?"`);
    } catch (err) {
      setStatus(`Verification failed: ${err instanceof Error ? err.message : String(err)}`);
    }
  };

  const handleLogoutCustomer = async () => {
    if (!window.NexusHub) return;
    try {
      await window.NexusHub("logoutCustomer");
      setStatus("Logged out! Widget switched back to unauthenticated guest view.");
    } catch (err) {
      setStatus(`Logout failed: ${err instanceof Error ? err.message : String(err)}`);
    }
  };

  return (
    <div className="min-h-screen bg-[#090a0d] p-8 text-slate-100">
      <div className="mx-auto max-w-2xl space-y-6 rounded-2xl border border-slate-800 bg-[#0e1017] p-6">
        <div>
          <span className="rounded-md bg-indigo-500/15 px-2 py-0.5 text-[11px] font-semibold uppercase tracking-wide text-indigo-300">
            Dev Only
          </span>
          <h1 className="mt-2 text-xl font-semibold text-white">Widget Customer Verification &amp; Fin AI Demo</h1>
          <p className="mt-1 text-xs text-slate-400">
            Simulates a merchant website embedding <code className="text-slate-200">widget.js</code>, signing a
            short-lived HS256 assertion, and calling <code className="text-slate-200">verifyCustomer</code> /{" "}
            <code className="text-slate-200">logoutCustomer</code>.
          </p>
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <label className="block space-y-1 text-xs">
            <span className="text-slate-400">Tenant ID (UUID)</span>
            <input
              value={tenantId}
              onChange={(e) => setTenantId(e.target.value)}
              placeholder="Workspace Tenant UUID"
              className="w-full rounded-lg border border-slate-700 bg-[#090a0d] px-3 py-2 text-xs text-white"
            />
          </label>
          <label className="block space-y-1 text-xs">
            <span className="text-slate-400">Web Widget Channel ID</span>
            <input
              value={channelId}
              onChange={(e) => setChannelId(e.target.value)}
              placeholder="Channel UUID"
              className="w-full rounded-lg border border-slate-700 bg-[#090a0d] px-3 py-2 text-xs text-white"
            />
          </label>
        </div>

        <label className="block space-y-1 text-xs">
          <span className="text-slate-400">API Base URL</span>
          <input
            value={apiBaseUrl}
            onChange={(e) => setApiBaseUrl(e.target.value)}
            className="w-full rounded-lg border border-slate-700 bg-[#090a0d] px-3 py-2 font-mono text-xs text-white"
          />
        </label>

        <button
          type="button"
          onClick={handleLoadWidget}
          className="rounded-lg bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-500"
        >
          {widgetLoaded ? "Reload Widget" : "1. Load Web Widget"}
        </button>

        <hr className="border-slate-800" />

        <div className="space-y-3">
          <label className="block space-y-1 text-xs">
            <span className="text-slate-400">Widget Identity Signing Key (from Settings &gt; Web Widget)</span>
            <input
              type="password"
              value={signingKey}
              onChange={(e) => setSigningKey(e.target.value)}
              placeholder="Paste HS256 signing key (>=32 chars)"
              className="w-full rounded-lg border border-slate-700 bg-[#090a0d] px-3 py-2 font-mono text-xs text-white"
            />
          </label>

          <label className="block space-y-1 text-xs">
            <span className="text-slate-400">Simulated Logged-in Customer (customerRef)</span>
            <input
              value={customerRef}
              onChange={(e) => setCustomerRef(e.target.value)}
              placeholder="shopper1"
              className="w-full rounded-lg border border-slate-700 bg-[#090a0d] px-3 py-2 font-mono text-xs text-white"
            />
          </label>

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={handleVerifyCustomer}
              className="rounded-lg bg-emerald-600 px-4 py-2 text-xs font-semibold text-white hover:bg-emerald-500"
            >
              2. Verify Customer (verifyCustomer)
            </button>
            <button
              type="button"
              onClick={handleLogoutCustomer}
              className="rounded-lg border border-slate-700 bg-slate-800 px-4 py-2 text-xs font-semibold text-slate-200 hover:bg-slate-700"
            >
              Logout Customer (logoutCustomer)
            </button>
          </div>
        </div>

        <div className="rounded-lg border border-slate-800 bg-[#090a0d] p-3 text-xs text-slate-300">
          <strong className="text-slate-400">Status: </strong>
          {status}
        </div>
      </div>
    </div>
  );
}
