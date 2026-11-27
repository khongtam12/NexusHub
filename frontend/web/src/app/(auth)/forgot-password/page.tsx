import type { Metadata } from "next";
import { ForgotPasswordPage } from "@/features/auth/forgot-password-page";

export const metadata: Metadata = {
  title: "Reset password — NexusHub",
  description:
    "Verify your email with a 6-digit code and set a new NexusHub password.",
};

export default function ForgotPasswordRoutePage() {
  return <ForgotPasswordPage />;
}
