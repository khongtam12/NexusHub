import type { Metadata } from "next";
import "./globals.css";
import { ToastContainer } from "@/components/ui/toast";
import { SystemAnnouncementBanner } from "@/components/common/system-announcement-banner";
import { AuthBootstrap } from "@/components/auth/auth-bootstrap";

export const metadata: Metadata = {
  title: "NexusHub — Omnichannel Support & Grounded AI Workspace",
  description:
    "Shared team inbox, knowledge base, Help Center, and citation-grounded Fin AI Agent in one multi-tenant workspace.",
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="vi" data-scroll-behavior="smooth" suppressHydrationWarning>
      <body className="min-h-screen bg-[var(--background)] text-[var(--foreground)] font-sans antialiased">
        <AuthBootstrap />
        <SystemAnnouncementBanner />
        {children}
        <ToastContainer />
      </body>
    </html>
  );
}
