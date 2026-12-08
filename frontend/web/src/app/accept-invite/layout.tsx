import { Suspense } from "react";

export const metadata = {
    title: "Accept invitation — NexusHub",
    description: "Accept an invitation to join a workspace on NexusHub.",
};

export default function AcceptInviteLayout({ children }: { children: React.ReactNode }) {
    return (
        <Suspense fallback={
            <div style={{
                minHeight: "100vh",
                display: "flex",
                alignItems: "center",
                justifyContent: "center",
                background: "linear-gradient(135deg, #0f0f23 0%, #1a1a3e 50%, #0f0f23 100%)",
                color: "rgba(255,255,255,0.6)",
                fontFamily: "var(--app-font-sans)",
                fontSize: "16px",
            }}>
                Loading...
            </div>
        }>
            {children}
        </Suspense>
    );
}
