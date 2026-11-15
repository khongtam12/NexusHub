"use client";

import { useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { membershipService } from "@/services/membership.service";
import { ApiError } from "@/services/api";

type Status = "loading" | "success" | "not_found" | "expired" | "already_used" | "user_not_found" | "unauthorized" | "plan_limit" | "error";

interface StatusConfig {
    title: string;
    description: string;
    color: string;
    icon: (color: string) => React.ReactNode;
}

const STATUS_CONFIG: Record<Status, StatusConfig> = {
    loading: {
        title: "Đang xử lý lời mời...",
        description: "Vui lòng chờ trong giây lát khi chúng tôi xác thực lời mời.",
        color: "#6366f1", // Indigo
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" style={{ animation: "spin 2s linear infinite" }}>
                <path d="M21 12a9 9 0 1 1-6.219-8.56" />
            </svg>
        ),
    },
    success: {
        title: "Đã xác thực lời mời",
        description: "Thành công! Đang chuyển bạn đến trang quản trị của workspace...",
        color: "#10b981", // Emerald
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M20 6 9 17l-5-5" />
            </svg>
        ),
    },
    not_found: {
        title: "Không tìm thấy lời mời",
        description: "Liên kết này không hợp lệ, không tồn tại hoặc đã bị hủy bỏ bởi quản trị viên.",
        color: "#f43f5e", // Rose
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <circle cx="12" cy="12" r="10" />
                <path d="M12 8v4" />
                <path d="M12 16h.01" />
            </svg>
        ),
    },
    expired: {
        title: "Lời mời đã hết hạn",
        description: "Thời hạn 24 giờ của lời mời này đã qua. Vui lòng yêu cầu gửi lại lời mời mới.",
        color: "#f59e0b", // Amber
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <circle cx="12" cy="12" r="10" />
                <polyline points="12 6 12 12 16 14" />
            </svg>
        ),
    },
    already_used: {
        title: "Lời mời đã được chấp nhận",
        description: "Bạn đã tham gia workspace này từ trước rồi. Đang chuyển bạn về dashboard...",
        color: "#8b5cf6", // Violet
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <path d="M22 11.08V12a10 10 0 1 1-5.93-9.14" />
                <polyline points="22 4 12 14.01 9 11.01" />
            </svg>
        ),
    },
    user_not_found: {
        title: "Email chưa khởi tạo tài khoản",
        description: "Bạn nhận được lời mời nhưng email này chưa có tài khoản NexusHub. Hãy đăng ký ngay.",
        color: "#3b82f6", // Blue
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
                <circle cx="9" cy="7" r="4" />
                <line x1="19" x2="19" y1="8" y2="14" />
                <line x1="22" x2="16" y1="11" y2="11" />
            </svg>
        ),
    },
    unauthorized: {
        title: "Tài khoản không trùng khớp",
        description: "Tài khoản đang đăng nhập hiện tại không khớp với email nhận lời mời. Vui lòng đăng xuất và đăng nhập đúng tài khoản.",
        color: "#f59e0b", // Amber
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <rect x="3" y="11" width="18" height="11" rx="2" ry="2" />
                <path d="M7 11V7a5 5 0 0 1 10 0v4" />
            </svg>
        ),
    },
    plan_limit: {
        title: "Workspace teammate limit reached",
        description: "This workspace cannot accept another active teammate on its current plan. Ask a workspace owner to review the plan, then try this invitation again.",
        color: "#8b5cf6",
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
                <circle cx="9" cy="7" r="4" />
                <path d="M19 8v6" />
                <path d="M16 11h6" />
            </svg>
        ),
    },
    error: {
        title: "Có lỗi xảy ra",
        description: "Không thể xử lý yêu cầu lúc này. Vui lòng nhấp vào nút kiểm tra lại hoặc thử lại sau.",
        color: "#f43f5e", // Rose
        icon: (color) => (
            <svg width="40" height="40" viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round">
                <circle cx="12" cy="12" r="10" />
                <line x1="15" x2="9" y1="9" y2="15" />
                <line x1="9" x2="15" y1="9" y2="15" />
            </svg>
        ),
    },
};

export default function AcceptInvitePage() {
    const router = useRouter();
    const searchParams = useSearchParams();
    const token = searchParams.get("token") ?? "";
    const email = searchParams.get("email") ?? "";
    const [status, setStatus] = useState<Status>(() => (token ? "loading" : "not_found"));
    const [tenantId, setTenantId] = useState<string | null>(null);

    useEffect(() => {
        if (!token) return;

        membershipService
            .acceptInvitation(token)
            .then((res) => {
                setTenantId(res.tenantId);
                setStatus("success");
                setTimeout(() => {
                    router.replace("/dashboard");
                }, 2000);
            })
            .catch((err: unknown) => {
                if (err instanceof ApiError) {
                    if (err.status === 404) {
                        const msg = err.message?.toLowerCase() ?? "";
                        if (msg.includes("user")) {
                            router.replace(`/register?inviteToken=${encodeURIComponent(token)}&email=${encodeURIComponent(email)}`);
                            return;
                        }
                        setStatus("not_found");
                    } else if (err.status === 410) {
                        setStatus("expired");
                    } else if (err.status === 409) {
                        setStatus("already_used");
                    } else if (err.status === 401) {
                        const currentUrl = window.location.href;
                        router.replace(`/login?redirect=${encodeURIComponent(currentUrl)}`);
                    } else if (err.status === 403) {
                        setStatus("unauthorized");
                    } else if (
                        err.status === 409 &&
                        ((err.data && typeof err.data === "object" &&
                            (err.data as { error?: unknown }).error === "AGENT_LIMIT_REACHED") ||
                            err.message.toLowerCase().includes("active teammate limit"))
                    ) {
                        setStatus("plan_limit");
                    } else {
                        setStatus("error");
                    }
                } else {
                    setStatus("error");
                }
            });
    }, [email, token, router]);

    const config = STATUS_CONFIG[status];

    return (
        <div style={styles.page}>
            {/* Elegant Background Blobs */}
            <div style={styles.blurBlob} />
            <div style={{ ...styles.blurBlob, ...styles.blurBlob2 }} />

            <div style={styles.card}>
                {/* Logo top center */}
                <div style={styles.logoRow}>
                    <div style={{ ...styles.logoDot, background: config.color }} />
                    <span style={styles.logoText}>NexusHub</span>
                </div>

                {/* Animated status ring container */}
                <div style={styles.iconWrapper}>
                    <div style={{
                        ...styles.statusPulse,
                        boxShadow: `0 0 40px ${config.color}24`,
                        borderColor: `${config.color}15`,
                    }}>
                        <div style={{
                            ...styles.iconCircle,
                            background: `${config.color}0a`,
                            borderColor: `${config.color}35`,
                        }}>
                            {config.icon(config.color)}
                        </div>
                    </div>
                </div>

                {/* Title & Desc */}
                <div style={styles.textGroup}>
                    <h1 style={styles.title}>{config.title}</h1>
                    <p style={styles.description}>{config.description}</p>
                </div>

                {/* Details / Action Button */}
                {status !== "loading" && status !== "success" && (
                    <div style={styles.actions}>
                        {status === "user_not_found" ? (
                            <button
                                id="btn-register"
                                style={{ ...styles.btn, background: config.color, boxShadow: `0 8px 24px ${config.color}35` }}
                                onClick={() => {
                                    const token = searchParams.get("token") ?? "";
                                    const email = searchParams.get("email") ?? "";
                                    router.replace(`/register?inviteToken=${encodeURIComponent(token)}&email=${encodeURIComponent(email)}`);
                                }}
                            >
                                Tạo tài khoản ngay
                            </button>
                        ) : (
                            <button
                                id="btn-go-login"
                                style={{ ...styles.btn, background: config.color, boxShadow: `0 8px 24px ${config.color}35` }}
                                onClick={() => router.replace("/login")}
                            >
                                Đi tới Đăng nhập
                            </button>
                        )}
                    </div>
                )}

                {/* Extra fine-grade info for success */}
                {status === "success" && tenantId && (
                    <div style={styles.badgeWrap}>
                        <span style={styles.badgeTitle}>WORKSPACE ID</span>
                        <code style={styles.badgeCode}>{tenantId}</code>
                    </div>
                )}
            </div>
        </div>
    );
}

const styles: Record<string, React.CSSProperties> = {
    page: {
        position: "relative",
        minHeight: "100vh",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        background: "#080710",
        fontFamily: "var(--app-font-sans)",
        padding: "24px",
        overflow: "hidden",
    },
    blurBlob: {
        position: "absolute",
        width: "500px",
        height: "500px",
        borderRadius: "50%",
        background: "linear-gradient(180deg, rgba(99,102,241,0.08) 0%, rgba(99,102,241,0) 100%)",
        top: "-150px",
        left: "-150px",
        filter: "blur(100px)",
        pointerEvents: "none",
    },
    blurBlob2: {
        background: "linear-gradient(180deg, rgba(168,85,247,0.06) 0%, rgba(168,85,247,0) 100%)",
        bottom: "-150px",
        right: "-150px",
        top: "auto",
        left: "auto",
    },
    card: {
        background: "rgba(255, 255, 255, 0.02)",
        border: "1px solid rgba(255, 255, 255, 0.05)",
        borderRadius: "28px",
        backdropFilter: "blur(40px)",
        WebkitBackdropFilter: "blur(40px)",
        padding: "54px 48px",
        maxWidth: "420px",
        width: "100%",
        display: "flex",
        flexDirection: "column",
        alignItems: "center",
        boxShadow: "0 30px 60px rgba(0, 0, 0, 0.4), inset 0 1px 0 rgba(255,255,255,0.05)",
        zIndex: 5,
    },
    logoRow: {
        display: "flex",
        alignItems: "center",
        gap: "8px",
        marginBottom: "36px",
    },
    logoDot: {
        width: "8px",
        height: "8px",
        borderRadius: "50%",
        transition: "background-color 0.4s ease",
    },
    logoText: {
        color: "rgba(255,255,255,0.9)",
        fontWeight: 600,
        fontSize: "15px",
        letterSpacing: "0.2px",
    },
    iconWrapper: {
        marginBottom: "28px",
        display: "flex",
        justifyContent: "center",
        alignItems: "center",
    },
    statusPulse: {
        padding: "8px",
        borderRadius: "50%",
        border: "1.5px solid",
        transition: "all 0.4s ease",
    },
    iconCircle: {
        width: "80px",
        height: "80px",
        borderRadius: "50%",
        border: "1px solid",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        transition: "all 0.4s ease",
    },
    textGroup: {
        textAlign: "center",
        display: "flex",
        flexDirection: "column",
        gap: "10px",
        marginBottom: "30px",
    },
    title: {
        fontSize: "20px",
        fontWeight: 600,
        color: "#ffffff",
        margin: 0,
        letterSpacing: "-0.3px",
    },
    description: {
        color: "rgba(255,255,255,0.45)",
        fontSize: "13.5px",
        lineHeight: "1.6",
        margin: 0,
    },
    actions: {
        width: "100%",
        display: "flex",
        justifyContent: "center",
    },
    btn: {
        width: "100%",
        padding: "13px 24px",
        borderRadius: "12px",
        border: "none",
        color: "#ffffff",
        fontWeight: 600,
        fontSize: "14px",
        cursor: "pointer",
        transition: "all 0.25s cubic-bezier(0.4, 0, 0.2, 1)",
    },
    badgeWrap: {
        background: "rgba(255, 255, 255, 0.02)",
        border: "1px solid rgba(255, 255, 255, 0.04)",
        borderRadius: "10px",
        padding: "10px 14px",
        display: "flex",
        alignItems: "center",
        justifyContent: "space-between",
        width: "100%",
        gap: "12px",
    },
    badgeTitle: {
        color: "rgba(255,255,255,0.3)",
        fontSize: "10px",
        fontWeight: 700,
        letterSpacing: "0.5px",
    },
    badgeCode: {
        color: "rgba(255,255,255,0.7)",
        fontFamily: "var(--app-font-mono)",
        fontSize: "12px",
    },
};

