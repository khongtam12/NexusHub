export function normalizeWidgetOrigins(input: string): string | null {
  const origins = new Set<string>();
  for (const part of input.split(",")) {
    const entry = part.trim();
    const local = /^(localhost|127\.0\.0\.1|\[::1\])(?=[:/?#]|$)/i.test(entry);
    const value = /^[a-z][a-z\d+.-]*:\/\//i.test(entry)
      ? entry
      : `${local ? "http" : "https"}://${entry}`;
    const authority = /^https?:\/\/([^/?#]+)(?:[/?#]|$)/i.exec(value)?.[1];
    if (!authority || /[\s@\\%*]/.test(authority) || authority.endsWith(":")) return null;

    try {
      const url = new URL(value);
      if (url.port === "0" || url.username || url.password) return null;
      origins.add(url.origin);
    } catch {
      return null;
    }
  }
  return [...origins].join(", ");
}
