"use client";

import { useEffect, useState } from "react";
import { Alert, Button, Form, Input, InputNumber, Modal, Select, Switch, Tag } from "antd";
import { ShieldCheck, Play } from "lucide-react";
import {
  integrationService,
  type TenantTool,
  type TestToolResponse,
} from "@/services/integration.service";

interface ToolTesterModalProps {
  tool: TenantTool | null;
  onClose: () => void;
}

export function ToolTesterModal({ tool, onClose }: ToolTesterModalProps) {
  const [form] = Form.useForm<Record<string, unknown>>();
  const [running, setRunning] = useState(false);
  const [result, setResult] = useState<TestToolResponse | null>(null);

  useEffect(() => {
    if (!tool) return;
    setResult(null);
    form.resetFields();
  }, [tool, form]);

  if (!tool) return null;

  const properties = tool.router_param_schema?.properties ?? {};
  const required = new Set(tool.router_param_schema?.required ?? []);
  const isVerified = tool.identity_policy === "VERIFIED_CUSTOMER";

  const handleRun = async (values: Record<string, unknown>) => {
    setRunning(true);
    setResult(null);
    try {
      const { __test_customer_ref, ...rawParams } = values;
      const cleanedParams: Record<string, unknown> = {};
      for (const [k, v] of Object.entries(rawParams)) {
        if (v !== undefined && v !== null && v !== "") {
          cleanedParams[k] = v;
        }
      }
      const res = await integrationService.testTool(tool.id, {
        params: cleanedParams,
        test_customer_ref: isVerified ? String(__test_customer_ref || "").trim() || null : null,
      });
      setResult(res);
    } catch (err) {
      setResult({
        ok: false,
        status_code: 500,
        elapsed_ms: 0,
        ownership_verified: false,
        formatted_reply: err instanceof Error ? err.message : "Test request failed",
        error_code: "TEST_FAILED",
      });
    } finally {
      setRunning(false);
    }
  };

  return (
    <Modal
      open={Boolean(tool)}
      title={
        <div className="flex items-center gap-2">
          <span>Test tool:</span>
          <code className="rounded bg-slate-800 px-2 py-0.5 text-xs text-indigo-300">{tool.code}</code>
        </div>
      }
      onCancel={onClose}
      footer={null}
      width={620}
      destroyOnHidden
    >
      <div className="mt-3 space-y-4">
        <p className="text-xs text-slate-400">{tool.description}</p>

        <Form form={form} layout="vertical" onFinish={handleRun}>
          {isVerified && (
            <div className="mb-4 rounded-xl border border-indigo-500/30 bg-indigo-500/5 p-3.5">
              <div className="mb-2 flex items-center gap-1.5 text-xs font-semibold text-indigo-300">
                <ShieldCheck className="h-4 w-4" />
                <span>Verified Customer Identity (Server-Injected)</span>
              </div>
              <p className="mb-3 text-xs text-slate-400">
                In live chat, <code className="text-slate-200">{tool.identity_param_name || "customerRef"}</code> is
                resolved from the verified Web Widget session in Redis — never from the LLM or chat message. Provide a
                test value below for dry-run verification.
              </p>
              <Form.Item
                name="__test_customer_ref"
                label={`Test ${tool.identity_param_name || "customerRef"}`}
                rules={[{ required: true, message: "Enter a test customer reference (e.g. shopper1)" }]}
                className="mb-0"
              >
                <Input placeholder="e.g. shopper1" />
              </Form.Item>
            </div>
          )}

          {Object.keys(properties).length === 0 ? (
            <p className="mb-4 rounded-lg border border-slate-800 bg-slate-900/50 px-3 py-2 text-xs text-slate-400">
              This tool requires no customer parameters.
            </p>
          ) : (
            Object.entries(properties).map(([paramName, schema]) => {
              const isReq = required.has(paramName);
              const label = `${paramName}${schema.description ? ` — ${schema.description}` : ""}`;
              if (schema.enum && schema.enum.length > 0) {
                return (
                  <Form.Item
                    key={paramName}
                    name={paramName}
                    label={label}
                    rules={isReq ? [{ required: true, message: `${paramName} is required` }] : undefined}
                  >
                    <Select
                      allowClear={!isReq}
                      placeholder={`Select ${paramName}`}
                      options={schema.enum.map((v) => ({ value: v, label: String(v) }))}
                    />
                  </Form.Item>
                );
              }
              if (schema.type === "integer" || schema.type === "number") {
                return (
                  <Form.Item
                    key={paramName}
                    name={paramName}
                    label={label}
                    rules={isReq ? [{ required: true, message: `${paramName} is required` }] : undefined}
                  >
                    <InputNumber className="w-full" placeholder={`Enter ${paramName}`} />
                  </Form.Item>
                );
              }
              if (schema.type === "boolean") {
                return (
                  <Form.Item key={paramName} name={paramName} label={label} valuePropName="checked">
                    <Switch />
                  </Form.Item>
                );
              }
              return (
                <Form.Item
                  key={paramName}
                  name={paramName}
                  label={label}
                  rules={isReq ? [{ required: true, message: `${paramName} is required` }] : undefined}
                >
                  <Input placeholder={`Enter ${paramName}`} />
                </Form.Item>
              );
            })
          )}

          <div className="flex items-center justify-end gap-2">
            <Button onClick={onClose}>Close</Button>
            <Button
              type="primary"
              htmlType="submit"
              loading={running}
              icon={<Play className="h-3.5 w-3.5" />}
              className="!border-0 !bg-indigo-600 hover:!bg-indigo-500"
            >
              Run test
            </Button>
          </div>
        </Form>

        {result && (
          <div className="space-y-3 rounded-xl border border-slate-800 bg-[#090a0d] p-4">
            <div className="flex flex-wrap items-center gap-2 text-xs">
              <Tag color={result.ok ? "green" : "red"}>{result.ok ? "PASS" : result.error_code || "FAILED"}</Tag>
              <span className="text-slate-400">HTTP {result.status_code}</span>
              <span className="text-slate-500">•</span>
              <span className="text-slate-400">{result.elapsed_ms} ms</span>
              {result.ownership_verified && (
                <>
                  <span className="text-slate-500">•</span>
                  <Tag color="blue">Ownership verified</Tag>
                </>
              )}
            </div>

            <div>
              <div className="mb-1 text-[11px] font-medium uppercase tracking-wide text-slate-500">
                Fin AI Output
              </div>
              <Alert
                type={result.ok ? "success" : "warning"}
                message={<span className="text-xs">{result.formatted_reply}</span>}
              />
            </div>

            {result.raw_preview !== undefined && result.raw_preview !== null && (
              <div>
                <div className="mb-1 text-[11px] font-medium uppercase tracking-wide text-slate-500">
                  Raw Payload Preview (Admin Only)
                </div>
                <pre className="max-h-48 overflow-auto rounded-lg border border-slate-800 bg-[#0d0e12] p-3 font-mono text-[11px] text-slate-300">
                  {typeof result.raw_preview === "string"
                    ? result.raw_preview
                    : JSON.stringify(result.raw_preview, null, 2)}
                </pre>
              </div>
            )}
          </div>
        )}
      </div>
    </Modal>
  );
}
