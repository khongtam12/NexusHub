"use client";

import React from "react";
import {
  LockOutlined,
  SafetyCertificateOutlined,
  HistoryOutlined,
} from "@ant-design/icons";

export function ProductionSafeguards() {
  return (
    <section className="pt-2 border-t border-[#242A35] space-y-3">
      <div className="flex items-center gap-2">
        <SafetyCertificateOutlined className="text-[#2CC9A1]" />
        <h2 className="text-sm font-semibold text-[#F5F6F8]">Production safeguards</h2>
        <span className="text-xs text-[#8B93A1]">· Runtime invariants enforced at pipeline</span>
      </div>

      <div className="grid gap-6 sm:grid-cols-3 pt-1">
        <div className="space-y-1">
          <div className="flex items-center gap-2 text-xs font-semibold text-[#F5F6F8]">
            <LockOutlined className="text-[#2CC9A1]" />
            <span>Fail-closed baseline</span>
          </div>
          <p className="text-xs text-[#B5BBC5] leading-relaxed">
            Unconfigured tenants or endpoints automatically resolve to Off. No turn executes in an indeterminate state.
          </p>
        </div>

        <div className="space-y-1">
          <div className="flex items-center gap-2 text-xs font-semibold text-[#F5F6F8]">
            <SafetyCertificateOutlined className="text-[#2CC9A1]" />
            <span>Dual-gate delivery check</span>
          </div>
          <p className="text-xs text-[#B5BBC5] leading-relaxed">
            Mode is checked at ingestion and re-verified immediately before generating dispatch to customers.
          </p>
        </div>

        <div className="space-y-1">
          <div className="flex items-center gap-2 text-xs font-semibold text-[#F5F6F8]">
            <HistoryOutlined className="text-[#2CC9A1]" />
            <span>Immutable audit trail</span>
          </div>
          <p className="text-xs text-[#B5BBC5] leading-relaxed">
            Every posture mutation records actor, timestamp, prior state, and operational change rationale.
          </p>
        </div>
      </div>
    </section>
  );
}
