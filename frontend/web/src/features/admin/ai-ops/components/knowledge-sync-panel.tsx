"use client";

import { useState } from "react";
import { Modal } from "antd";
import { RefreshCw } from "lucide-react";
import type { AdminTenantResponse } from "@/services/admin-tenant.service";
import { MODE_LABELS } from "../ai-ops-utils";

interface KnowledgeSyncPanelProps {
  currentTenant?: AdminTenantResponse;
  tenantId: string;
  isSuperAdmin: boolean;
  resyncing: boolean;
  lastResyncInfo: { at: string; summary: string } | null;
  onConfirmResync: () => Promise<void>;
}

export function KnowledgeSyncPanel({
  currentTenant,
  tenantId,
  isSuperAdmin,
  resyncing,
  lastResyncInfo,
  onConfirmResync,
}: KnowledgeSyncPanelProps) {
  const [confirmOpen, setConfirmOpen] = useState(false);

  const handleConfirm = async () => {
    await onConfirmResync();
    setConfirmOpen(false);
  };

  return (
    <>
      <section className="flex flex-col rounded-xl border border-white/[0.08] bg-[#111318] lg:col-span-5">
        <div className="border-b border-white/[0.06] px-5 py-3.5">
          <h2 className="text-sm font-semibold text-[#F5F6F8]">Đồng bộ cơ sở tri thức</h2>
        </div>

        <div className="flex flex-1 flex-col justify-between gap-4 p-5">
          <div className="grid grid-cols-2 gap-x-4 gap-y-3 text-xs">
            <div>
              <div className="text-[#6B7280]">Workspace đang chọn</div>
              <div className="mt-0.5 truncate font-medium text-[#F5F6F8]">
                {currentTenant ? currentTenant.name : "Tất cả workspace"}
              </div>
            </div>

            <div>
              <div className="text-[#6B7280]">Gói dịch vụ</div>
              <div className="mt-0.5 font-medium text-[#D1D7E0]">
                {currentTenant
                  ? currentTenant.planName ?? currentTenant.planCode ?? "Chưa đăng ký"
                  : "—"}
              </div>
            </div>

            <div>
              <div className="text-[#6B7280]">Chế độ hoạt động</div>
              <div className="mt-0.5 font-medium text-[#D1D7E0]">
                {currentTenant
                  ? MODE_LABELS[currentTenant.activeMode] ?? currentTenant.activeMode
                  : "—"}
              </div>
            </div>

            <div>
              <div className="text-[#6B7280]">Giới hạn KB</div>
              <div className="mt-0.5 font-medium text-[#D1D7E0]">
                {currentTenant
                  ? currentTenant.maxKbSizeMb != null
                    ? `${currentTenant.maxKbSizeMb.toLocaleString("vi-VN")} MB`
                    : "Không giới hạn"
                  : "—"}
              </div>
            </div>
          </div>

          <div className="rounded-lg border border-white/[0.07] bg-[#141720] p-3.5">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="min-w-0 flex-1">
                <div className="text-xs font-medium text-[#F5F6F8]">Đồng bộ lại kho tri thức</div>
                <p className="mt-0.5 text-[11px] text-[#6B7280]">
                  Chạy lại quy trình tách đoạn, tạo vector và lập chỉ mục tài liệu cho workspace.
                </p>
              </div>

              {isSuperAdmin ? (
                <button
                  type="button"
                  disabled={!tenantId || resyncing}
                  onClick={() => setConfirmOpen(true)}
                  className="inline-flex shrink-0 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:cursor-not-allowed disabled:opacity-45"
                >
                  <RefreshCw className={`h-3.5 w-3.5 ${resyncing ? "animate-spin" : ""}`} />
                  {resyncing ? "Đang đồng bộ..." : "Đồng bộ ngay"}
                </button>
              ) : (
                <span className="text-[11px] text-[#6B7280]">Chỉ dành cho SUPER_ADMIN</span>
              )}
            </div>

            {!tenantId && isSuperAdmin && (
              <p className="mt-2 text-[11px] text-[#6B7280]">
                Chọn một workspace cụ thể ở góc phải phía trên để kích hoạt đồng bộ.
              </p>
            )}

            {lastResyncInfo && (
              <div className="mt-2.5 border-t border-white/[0.06] pt-2 text-[11px] text-emerald-300">
                Đã kích hoạt lúc {lastResyncInfo.at} ·{" "}
                <span className="text-[#9BA3B2]">{lastResyncInfo.summary}</span>
              </div>
            )}
          </div>
        </div>
      </section>

      <Modal
        open={confirmOpen}
        onCancel={() => setConfirmOpen(false)}
        footer={null}
        destroyOnHidden
        width={440}
        title={null}
        styles={{ body: { padding: 0 } }}
      >
        <div className="p-6">
          <h3 className="text-base font-semibold text-[#F5F6F8]">Xác nhận đồng bộ lại tri thức</h3>
          <p className="mt-2 text-xs leading-relaxed text-[#9BA3B2]">
            Hệ thống sẽ chạy lại toàn bộ quá trình tách đoạn, tạo vector và lập chỉ mục tài liệu cho
            workspace <span className="font-medium text-[#F5F6F8]">{currentTenant?.name}</span>.
            Quá trình này có thể mất vài phút tuỳ dung lượng kho tri thức.
          </p>
          <div className="mt-6 flex items-center justify-end gap-2.5 border-t border-white/[0.08] pt-4">
            <button
              type="button"
              onClick={() => setConfirmOpen(false)}
              disabled={resyncing}
              className="rounded-lg border border-white/[0.1] bg-transparent px-4 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05] disabled:opacity-50"
            >
              Huỷ
            </button>
            <button
              type="button"
              onClick={() => void handleConfirm()}
              disabled={resyncing}
              className="rounded-lg bg-[#F5F6F8] px-4 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:opacity-50"
            >
              {resyncing ? "Đang kích hoạt..." : "Xác nhận đồng bộ"}
            </button>
          </div>
        </div>
      </Modal>
    </>
  );
}

