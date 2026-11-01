"use client";

import { useState, type ReactNode } from "react";
import { getAvatarColor, getInitials } from "@/lib/avatar";

export interface AvatarProps {
  src?: string | null;
  name?: string | null;
  seed?: string | null;
  size?: number;
  shape?: "circle" | "rounded";
  fallback?: ReactNode;
  badge?: ReactNode;
  className?: string;
}

export function Avatar({
  src,
  name,
  seed,
  size = 36,
  shape = "circle",
  fallback,
  badge,
  className = "",
}: AvatarProps) {
  const [failedSrc, setFailedSrc] = useState<string | null>(null);
  const showImage = !!src && failedSrc !== src;

  if (!showImage && fallback !== undefined) {
    return <>{fallback}</>;
  }

  const radius = shape === "circle" ? "rounded-full" : "rounded-lg";
  const box = { width: size, height: size };

  const body = showImage ? (
    <img
      src={src}
      alt={name || ""}
      onError={() => setFailedSrc(src)}
      className={`shrink-0 object-cover ${radius} ${className}`}
      style={box}
    />
  ) : (
    <span
      aria-hidden={!name}
      title={name || undefined}
      className={`flex shrink-0 select-none items-center justify-center font-semibold text-white ${radius} ${className}`}
      style={{ ...box, backgroundColor: getAvatarColor(seed || name), fontSize: Math.max(9, Math.round(size * 0.4)) }}
    >
      {getInitials(name)}
    </span>
  );

  if (!badge) return body;

  return (
    <span className="relative inline-flex shrink-0" style={box}>
      {body}
      <span className="absolute -bottom-1 -right-1">{badge}</span>
    </span>
  );
}
