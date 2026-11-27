import type { Metadata } from "next";
import { Suspense } from "react";
import { RegisterForm } from "./register-form";

export const metadata: Metadata = {
  title: "Create workspace — NexusHub",
  description:
    "Set up your NexusHub account and workspace with a 14-day Essential trial.",
};

export default function RegisterRoutePage() {
  return (
    <Suspense
      fallback={
        <div className="flex min-h-screen items-center justify-center bg-[#FAFAFB] text-sm font-medium text-slate-600">
          Loading sign-up...
        </div>
      }
    >
      <RegisterForm />
    </Suspense>
  );
}
