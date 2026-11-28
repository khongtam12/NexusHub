import React from "react";

export function InstagramBrandIcon({ className = "h-[1.05em] w-[1.05em] shrink-0" }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2.1}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden="true"
    >
      <rect width="18" height="18" x="3" y="3" rx="5" ry="5" />
      <circle cx="12" cy="12" r="4" />
      <circle cx="17.2" cy="6.8" r="1.1" fill="currentColor" stroke="none" />
    </svg>
  );
}

export function TelegramBrandIcon({ className = "h-[1.05em] w-[1.05em] shrink-0" }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="currentColor"
      className={className}
      aria-hidden="true"
    >
      <path d="M21.94 4.66a1.1 1.1 0 0 0-1.15-.19L2.76 11.42a1.05 1.05 0 0 0 .08 1.98l4.47 1.4 1.72 5.42a.95.95 0 0 0 1.56.4l2.5-2.46 4.63 3.41a1.1 1.1 0 0 0 1.72-.66l2.77-15.13a1.1 1.1 0 0 0-.27-1.12ZM9.45 14.37l8.2-6.18-6.48 7.64-.26 3.06-1.46-4.52Z" />
    </svg>
  );
}

