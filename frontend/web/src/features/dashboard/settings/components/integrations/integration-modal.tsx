"use client";

import { useEffect, useState } from "react";
import { Alert, Button, Form, Input, InputNumber, Modal, Select, Switch } from "antd";
import {
  ApiOutlined,
  CheckCircleOutlined,
  CodeOutlined,
  DownOutlined,
  LockOutlined,
  RightOutlined,
  ThunderboltOutlined,
} from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  integrationService,
  type DiscoverySummaryResponse,
  type IntegrationAuthType,
  type IntegrationKind,
  type TenantIntegration,
} from "@/services/integration.service";

interface IntegrationModalProps {
  open: boolean;
  editing: TenantIntegration | null;
  onClose: () => void;
  onSaved: (summary: DiscoverySummaryResponse | null, updated?: TenantIntegration) => void;
}

interface FormValues {
  kind: IntegrationKind;
  name: string;
  spec_url?: string;
  base_url?: string;
  inline_spec?: string;
  mcp_endpoint?: string;
  auth_type: IntegrationAuthType;
  auth_header_name?: string;
  secret_value?: string;
  timeout_ms: number;
}

interface ParsedMcpConfig {
  name?: string;
  endpoint: string;
  auth_type: IntegrationAuthType;
  auth_header_name?: string;
  secret_value?: string;
}

function parseMcpJsonConfig(raw: string): { ok: true; data: ParsedMcpConfig } | { ok: false; error: string } {
  const trimmed = raw.trim();
  if (!trimmed) {
    return { ok: false, error: "Please paste a JSON configuration block first." };
  }
  let parsed: unknown;
  try {
    parsed = JSON.parse(trimmed);
  } catch {
    return { ok: false, error: "Invalid JSON syntax. Please copy the full JSON block including braces." };
  }
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    return { ok: false, error: "Expected a JSON object (e.g. { \"mcpServers\": { ... } })." };
  }

  const root = parsed as Record<string, unknown>;
  let serverName: string | undefined;
  let serverObj: Record<string, unknown> | null = null;

  const container =
    (root.mcpServers && typeof root.mcpServers === "object" && !Array.isArray(root.mcpServers)
      ? (root.mcpServers as Record<string, unknown>)
      : null) ||
    (root.servers && typeof root.servers === "object" && !Array.isArray(root.servers)
      ? (root.servers as Record<string, unknown>)
      : null);

  if (container) {
    const firstKey = Object.keys(container)[0];
    if (!firstKey || !container[firstKey] || typeof container[firstKey] !== "object") {
      return { ok: false, error: "No server entry found inside mcpServers." };
    }
    serverName = firstKey;
    serverObj = container[firstKey] as Record<string, unknown>;
  } else {
    serverObj = root;
    if (typeof root.name === "string" && root.name.trim()) {
      serverName = root.name.trim();
    }
  }

  const endpointCandidate = serverObj.url ?? serverObj.serverUrl ?? serverObj.endpoint;
  if (typeof endpointCandidate !== "string" || !endpointCandidate.trim()) {
    return { ok: false, error: "Missing \"url\" field for the MCP HTTP endpoint." };
  }
  const endpoint = endpointCandidate.trim();

  let auth_type: IntegrationAuthType = "NONE";
  let auth_header_name = "X-API-Key";
  let secret_value = "";

  const headers = serverObj.headers;
  if (headers && typeof headers === "object" && !Array.isArray(headers)) {
    const entries = Object.entries(headers as Record<string, unknown>).filter(
      ([k, v]) => k.trim() && typeof v === "string" && v.trim(),
    ) as [string, string][];

    if (entries.length > 0) {
      const authEntry = entries.find(([k]) => k.toLowerCase() === "authorization") ?? entries[0];
      const [headerKey, headerVal] = [authEntry[0].trim(), authEntry[1].trim()];
      if (headerKey.toLowerCase() === "authorization" && /^bearer\s+/i.test(headerVal)) {
        auth_type = "BEARER";
        secret_value = headerVal.replace(/^bearer\s+/i, "").trim();
      } else {
        auth_type = "API_KEY_HEADER";
        auth_header_name = headerKey;
        secret_value = headerVal;
      }
    }
  }

  return {
    ok: true,
    data: {
      name: serverName,
      endpoint,
      auth_type,
      auth_header_name,
      secret_value,
    },
  };
}

export function IntegrationModal({ open, editing, onClose, onSaved }: IntegrationModalProps) {
  const [form] = Form.useForm<FormValues>();
  const [submitting, setSubmitting] = useState(false);
  const [useInlineSpec, setUseInlineSpec] = useState(false);
  const [showAdvanced, setShowAdvanced] = useState(false);
  const [showMcpPaste, setShowMcpPaste] = useState(false);
  const [mcpJsonInput, setMcpJsonInput] = useState("");
  const [mcpPasteError, setMcpPasteError] = useState<string | null>(null);
  const [mcpPasteSuccess, setMcpPasteSuccess] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const kind = Form.useWatch("kind", form) ?? editing?.kind ?? "OPENAPI";
  const authType = Form.useWatch("auth_type", form) ?? editing?.auth_type ?? "NONE";
  const timeoutMs = Form.useWatch("timeout_ms", form) ?? editing?.timeout_ms ?? 5000;

  useEffect(() => {
    if (!open) return;
    setErrorMsg(null);
    setUseInlineSpec(false);
    setShowMcpPaste(false);
    setMcpJsonInput("");
    setMcpPasteError(null);
    setMcpPasteSuccess(null);

    if (editing) {
      setShowAdvanced(Boolean(editing.base_url && editing.kind === "OPENAPI") || editing.timeout_ms !== 5000);
      form.setFieldsValue({
        kind: editing.kind,
        name: editing.name,
        spec_url: editing.spec_url ?? "",
        base_url: editing.base_url ?? "",
        mcp_endpoint: editing.mcp_endpoint ?? "",
        auth_type: editing.auth_type,
        auth_header_name: editing.auth_header_name || "X-API-Key",
        secret_value: "",
        timeout_ms: editing.timeout_ms,
      });
    } else {
      setShowAdvanced(false);
      form.resetFields();
      form.setFieldsValue({
        kind: "OPENAPI",
        auth_type: "NONE",
        auth_header_name: "X-API-Key",
        timeout_ms: 5000,
      });
    }
  }, [open, editing, form]);

  const handleApplyMcpJson = (rawText?: string) => {
    const source = rawText ?? mcpJsonInput;
    const result = parseMcpJsonConfig(source);
    if (!result.ok) {
      setMcpPasteError(result.error);
      setMcpPasteSuccess(null);
      return;
    }
    const { data } = result;
    const currentName = form.getFieldValue("name");
    form.setFieldsValue({
      kind: "MCP",
      name: data.name || currentName || "",
      mcp_endpoint: data.endpoint,
      auth_type: data.auth_type,
      auth_header_name: data.auth_header_name || "X-API-Key",
      secret_value: data.secret_value || "",
    });
    setMcpPasteError(null);
    setMcpPasteSuccess(
      data.auth_type === "API_KEY_HEADER"
        ? `Auto-filled endpoint and "${data.auth_header_name}" header.`
        : data.auth_type === "BEARER"
          ? "Auto-filled endpoint and Bearer token."
          : "Auto-filled endpoint (no auth headers detected).",
    );
    setShowMcpPaste(false);
  };

  const handleSubmit = async (values: FormValues) => {
    setErrorMsg(null);
    setSubmitting(true);
    try {
      const effectiveTimeout = values.timeout_ms ?? 5000;
      if (editing) {
        const updated = await integrationService.updateIntegration(editing.id, {
          name: values.name.trim(),
          base_url: values.base_url?.trim() || "",
          spec_url: values.spec_url?.trim() || null,
          mcp_endpoint: values.mcp_endpoint?.trim() || null,
          auth_type: values.auth_type,
          auth_header_name: values.auth_header_name?.trim() || "X-API-Key",
          secret_value: values.secret_value?.trim() || null,
          timeout_ms: effectiveTimeout,
        });
        toast.success("Integration updated");
        onSaved(null, updated);
      } else {
        const summary = await integrationService.createIntegration({
          kind: values.kind,
          name: values.name.trim(),
          base_url: values.base_url?.trim() || "",
          spec_url: useInlineSpec ? null : values.spec_url?.trim() || null,
          inline_spec: useInlineSpec ? values.inline_spec?.trim() || null : null,
          mcp_endpoint: values.mcp_endpoint?.trim() || null,
          auth_type: values.auth_type,
          auth_header_name: values.auth_header_name?.trim() || "X-API-Key",
          secret_value: values.secret_value?.trim() || null,
          timeout_ms: effectiveTimeout,
        });
        toast.success(`Connected & discovered ${summary.tools.length} tool(s)`);
        onSaved(summary);
      }
    } catch (err) {
      const msg = err instanceof ApiError && err.message ? err.message : "Failed to save integration";
      setErrorMsg(msg);
    } finally {
      setSubmitting(false);
    }
  };

  const selectProtocol = (next: IntegrationKind) => {
    if (editing) return;
    form.setFieldValue("kind", next);
    setErrorMsg(null);
    setMcpPasteError(null);
    setMcpPasteSuccess(null);
  };

  return (
    <Modal
      open={open}
      title={editing ? "Edit integration" : "Connect API or MCP server"}
      onCancel={onClose}
      footer={null}
      width={620}
      destroyOnHidden
    >
      <Form<FormValues> form={form} layout="vertical" onFinish={handleSubmit} className="mt-4">
        {errorMsg && <Alert type="error" showIcon message={errorMsg} className="mb-4" />}

        {/* Protocol selector — high contrast cards */}
        <Form.Item name="kind" label="Connection type" rules={[{ required: true }]}>
          <div className="grid grid-cols-2 gap-3">
            <button
              type="button"
              disabled={Boolean(editing)}
              onClick={() => selectProtocol("OPENAPI")}
              className={`flex flex-col items-start rounded-xl border p-3 text-left transition ${
                kind === "OPENAPI"
                  ? "border-indigo-500 bg-indigo-500/15 text-white ring-1 ring-indigo-500/40"
                  : "border-slate-800 bg-slate-900/60 text-slate-400 hover:border-slate-700 hover:text-slate-200"
              } ${editing ? "cursor-not-allowed opacity-70" : "cursor-pointer"}`}
            >
              <div className="flex items-center gap-2 text-sm font-semibold">
                <ApiOutlined className={kind === "OPENAPI" ? "text-indigo-400" : "text-slate-500"} />
                <span>OpenAPI / Swagger</span>
              </div>
              <span className="mt-1 text-[11px] text-slate-400">
                Import read-only GET endpoints from a spec URL or JSON/YAML
              </span>
            </button>

            <button
              type="button"
              disabled={Boolean(editing)}
              onClick={() => selectProtocol("MCP")}
              className={`flex flex-col items-start rounded-xl border p-3 text-left transition ${
                kind === "MCP"
                  ? "border-indigo-500 bg-indigo-500/15 text-white ring-1 ring-indigo-500/40"
                  : "border-slate-800 bg-slate-900/60 text-slate-400 hover:border-slate-700 hover:text-slate-200"
              } ${editing ? "cursor-not-allowed opacity-70" : "cursor-pointer"}`}
            >
              <div className="flex items-center gap-2 text-sm font-semibold">
                <ThunderboltOutlined className={kind === "MCP" ? "text-indigo-400" : "text-slate-500"} />
                <span>MCP Server (HTTP)</span>
              </div>
              <span className="mt-1 text-[11px] text-slate-400">
                Connect any remote MCP server or paste its JSON config
              </span>
            </button>
          </div>
        </Form.Item>

        {/* Quick paste MCP JSON helper */}
        {kind === "MCP" && !editing && (
          <div className="mb-4 rounded-xl border border-indigo-500/30 bg-indigo-500/[0.06] p-3">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2 text-xs text-slate-200">
                <CodeOutlined className="text-indigo-400" />
                <span>Have an MCP JSON config? Paste it to auto-fill all fields.</span>
              </div>
              <Button
                size="small"
                type={showMcpPaste ? "default" : "primary"}
                onClick={() => {
                  setShowMcpPaste((prev) => !prev);
                  setMcpPasteError(null);
                }}
                className={
                  showMcpPaste
                    ? ""
                    : "!border-0 !bg-indigo-600 !text-xs !font-medium hover:!bg-indigo-500"
                }
              >
                {showMcpPaste ? "Hide" : "Paste MCP JSON"}
              </Button>
            </div>

            {mcpPasteSuccess && !showMcpPaste && (
              <div className="mt-2 flex items-center gap-1.5 text-xs text-emerald-400">
                <CheckCircleOutlined />
                <span>{mcpPasteSuccess}</span>
              </div>
            )}

            {showMcpPaste && (
              <div className="mt-3 space-y-2">
                <Input.TextArea
                  rows={5}
                  value={mcpJsonInput}
                  onChange={(e) => {
                    setMcpJsonInput(e.target.value);
                    setMcpPasteError(null);
                  }}
                  onPaste={(e) => {
                    const pasted = e.clipboardData?.getData("text");
                    if (pasted && pasted.trim().startsWith("{")) {
                      setTimeout(() => handleApplyMcpJson(pasted), 0);
                    }
                  }}
                  placeholder={`{\n  "mcpServers": {\n    "my-server": {\n      "url": "https://example.com/api/mcp",\n      "headers": { "X-MCP-Key": "..." }\n    }\n  }\n}`}
                  className="font-mono text-xs"
                />
                {mcpPasteError && <p className="text-xs text-rose-400">{mcpPasteError}</p>}
                <div className="flex justify-end">
                  <Button
                    size="small"
                    type="primary"
                    onClick={() => handleApplyMcpJson()}
                    className="!border-0 !bg-indigo-600 hover:!bg-indigo-500"
                  >
                    Fill form from JSON
                  </Button>
                </div>
              </div>
            )}
          </div>
        )}

        <Form.Item
          name="name"
          label="Connection name"
          rules={[{ required: true, message: "Please enter a connection name" }]}
        >
          <Input placeholder={kind === "OPENAPI" ? "e.g. Store Order API" : "e.g. Penta Music MCP"} />
        </Form.Item>

        {kind === "OPENAPI" ? (
          <>
            {!editing && (
              <div className="mb-3 flex items-center justify-between rounded-lg border border-slate-800 bg-slate-900/50 px-3 py-2 text-xs text-slate-300">
                <span>Paste OpenAPI JSON/YAML directly instead of fetching a URL</span>
                <Switch size="small" checked={useInlineSpec} onChange={setUseInlineSpec} />
              </div>
            )}

            {useInlineSpec && !editing ? (
              <Form.Item
                name="inline_spec"
                label="OpenAPI specification (JSON or YAML)"
                rules={[{ required: true, message: "Please paste an OpenAPI specification" }]}
              >
                <Input.TextArea
                  rows={6}
                  placeholder='{"openapi":"3.0.3","paths":{...}}'
                  className="font-mono text-xs"
                />
              </Form.Item>
            ) : (
              <Form.Item
                name="spec_url"
                label="OpenAPI spec URL"
                rules={[
                  {
                    required: !editing,
                    message: "Enter your OpenAPI spec URL (e.g. https://api.example.com/openapi.json)",
                  },
                ]}
                extra="Only read-only GET operations are imported. All discovered tools start disabled until you turn them on."
              >
                <Input placeholder="https://api.example.com/openapi.json" />
              </Form.Item>
            )}
          </>
        ) : (
          <Form.Item
            name="mcp_endpoint"
            label="MCP HTTP endpoint URL"
            rules={[{ required: true, message: "Please enter the MCP endpoint URL" }]}
            extra="Tools marked destructive are skipped automatically. Tools without read-only hints are flagged as Unverified and start disabled."
          >
            <Input placeholder="https://mcp.example.com/api/mcp" />
          </Form.Item>
        )}

        {/* Authentication section */}
        <Form.Item
          name="auth_type"
          label="Authentication"
          extra={
            authType === "API_KEY_HEADER"
              ? "Sends your key in a custom request header (e.g. X-API-Key or X-MCP-Key)."
              : authType === "BEARER"
                ? "Sends Authorization: Bearer <token> on every request."
                : "No authentication header will be sent."
          }
        >
          <Select
            options={[
              { value: "NONE", label: "None (Public endpoint)" },
              { value: "BEARER", label: "Bearer Token (Authorization: Bearer ...)" },
              { value: "API_KEY_HEADER", label: "API Key Header (e.g. X-API-Key, X-MCP-Key)" },
            ]}
          />
        </Form.Item>

        {authType === "API_KEY_HEADER" && (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <Form.Item
              name="auth_header_name"
              label="Header name"
              rules={[{ required: true, message: "Header name is required" }]}
            >
              <Input placeholder="X-API-Key or X-MCP-Key" />
            </Form.Item>

            <Form.Item
              name="secret_value"
              label="API key value"
              rules={[
                {
                  required: !editing || !editing.has_secret,
                  message: "Please enter the API key",
                },
              ]}
            >
              <Input.Password placeholder="Paste API key" autoComplete="new-password" />
            </Form.Item>
          </div>
        )}

        {authType === "BEARER" && (
          <Form.Item
            name="secret_value"
            label="Bearer token"
            rules={[
              {
                required: !editing || !editing.has_secret,
                message: "Please enter the bearer token",
              },
            ]}
          >
            <Input.Password placeholder="Paste bearer token" autoComplete="new-password" />
          </Form.Item>
        )}

        {authType !== "NONE" && (
          <p className="-mt-3 mb-4 flex items-center gap-1.5 text-[11px] text-slate-400">
            <LockOutlined className="text-slate-500" />
            <span>
              {editing?.has_secret
                ? `Stored encrypted (${editing.secret_hint || "configured"}). Leave blank to keep existing key.`
                : "Encrypted with AES-256-GCM at rest and never exposed to Fin AI prompts or browsers."}
            </span>
          </p>
        )}

        {/* Collapsible Advanced options */}
        <div className="mb-4 rounded-lg border border-slate-800/80 bg-slate-900/40">
          <button
            type="button"
            onClick={() => setShowAdvanced((prev) => !prev)}
            className="flex w-full cursor-pointer items-center justify-between px-3 py-2 text-xs font-medium text-slate-300 transition hover:text-white"
          >
            <span className="flex items-center gap-1.5">
              {showAdvanced ? <DownOutlined className="text-[10px]" /> : <RightOutlined className="text-[10px]" />}
              <span>Advanced options</span>
            </span>
            <span className="text-[11px] font-normal text-slate-500">
              Timeout: {timeoutMs} ms{kind === "OPENAPI" ? " • Base URL override" : ""}
            </span>
          </button>

          <div className={showAdvanced ? "border-t border-slate-800/80 px-3 pt-3" : "hidden"}>
            {kind === "OPENAPI" && (
              <Form.Item
                name="base_url"
                label="Base URL override (optional)"
                extra="Only needed if your OpenAPI spec does not define a servers URL or uses a different host."
              >
                <Input placeholder="https://api.example.com" />
              </Form.Item>
            )}

            <Form.Item
              name="timeout_ms"
              label="Request timeout (ms)"
              extra="Maximum time Fin AI waits for this server to respond (500 – 5000 ms)."
            >
              <InputNumber min={500} max={5000} step={250} className="w-full" />
            </Form.Item>
          </div>
        </div>

        <div className="mt-5 flex items-center justify-between gap-2">
          <span className="text-xs text-slate-400">
            {submitting && !editing ? "Connecting and scanning available tools..." : ""}
          </span>
          <div className="flex items-center gap-2">
            <Button onClick={onClose} disabled={submitting}>
              Cancel
            </Button>
            <Button
              type="primary"
              htmlType="submit"
              loading={submitting}
              className="!border-0 !bg-indigo-600 hover:!bg-indigo-500"
            >
              {submitting
                ? editing
                  ? "Saving..."
                  : "Discovering tools..."
                : editing
                  ? "Save changes"
                  : "Discover & connect"}
            </Button>
          </div>
        </div>
      </Form>
    </Modal>
  );
}
