"use client";

import React from "react";

export function AssignmentsWorkloadTab() {
    return (
        <div className="space-y-6">
            {/* Workload Banner */}
            <div className="rounded-xl border border-white/5 bg-[#12141a] p-8 flex flex-col items-center text-center">
                <div className="h-12 w-12 rounded-full bg-indigo-500/10 text-indigo-400 flex items-center justify-center mb-4">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="h-6 w-6">
                        <path strokeLinecap="round" strokeLinejoin="round" d="M3 13.125C3 12.504 3.504 12 4.125 12h2.25c.621 0 1.125.504 1.125 1.125v6.75C7.5 20.496 6.996 21 6.375 21h-2.25A1.125 1.125 0 013 19.875v-6.75zM9.75 8.625c0-.621.504-1.125 1.125-1.125h2.25c.621 0 1.125.504 1.125 1.125v11.25c0 .621-.504 1.125-1.125 1.125h-2.25a1.125 1.125 0 01-1.125-1.125V8.625zM16.5 4.125c0-.621.504-1.125 1.125-1.125h2.25C20.496 3 21 3.504 21 4.125v15.75c0 .621-.504 1.125-1.125 1.125h-2.25a1.125 1.125 0 01-1.125-1.125V4.125z" />
                    </svg>
                </div>
                <h2 className="text-sm font-bold text-white mb-2">Stay in control with workload management</h2>
                <p className="text-xs text-slate-400 max-w-md leading-relaxed mb-6">
                    Phân bổ tự động hội thoại thông minh theo tải lượng công việc thực tế của từng nhân viên. Tránh tình trạng quá tải hoặc phân phối không đều.
                </p>
                <div className="flex gap-4">
                    <button className="rounded-md bg-indigo-600 px-4 py-2 text-xs font-bold text-white hover:bg-indigo-500 transition">
                        Get the feature
                    </button>
                    <button className="text-xs font-bold text-slate-400 hover:text-white transition">
                        Tìm hiểu Workload management
                    </button>
                </div>
            </div>
        </div>
    );
}
