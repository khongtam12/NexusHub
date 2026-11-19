import type { Metadata } from "next";
import { LoginPage } from "@/features/auth/login-page";

export const metadata: Metadata = {
  title: "Sign in — NexusHub",
  description: "Sign in to your NexusHub omnichannel support and Fin AI workspace.",
};

export default function LoginRoutePage() {
  return <LoginPage />;
}
