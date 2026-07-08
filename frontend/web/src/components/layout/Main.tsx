import type { ReactNode } from "react";

export default function Main({
  children,
  className = "",
}: {
  children: ReactNode;
  className?: string;
}) {
  return (
    <main className={["flex-1 overflow-auto", className].join(" ")}>{children}</main>
  );
}

