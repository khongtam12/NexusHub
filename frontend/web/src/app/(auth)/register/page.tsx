"use client";

import { Suspense } from "react";
import { RegisterForm } from "./register-form";

export default function RegisterRoutePage() {
    return (
        <Suspense fallback={
            <div style={{
                minHeight: "100vh", display: "flex",
                alignItems: "center", justifyContent: "center",
                background: "#fff", color: "#888", fontFamily: "var(--app-font-sans)"
            }}>
                Đang tải...
            </div>
        }>
            <RegisterForm />
        </Suspense>
    );
}
