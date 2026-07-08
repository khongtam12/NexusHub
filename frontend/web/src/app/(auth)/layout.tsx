import type { ReactNode } from "react";
import "../layout.css";

export default function AuthLayout({
  children,
}: {
  children: ReactNode;
}) {
  return (
    <div className="authPage min-h-screen">
      <div className="authCardWrap">
        <div className="authCard" aria-label="Auth">
          {children}
        </div>
      </div>
    </div>
  );
}

