const AVATAR_COLORS = ["#3b82f6", "#8b5cf6", "#ec4899", "#f97316", "#10b981", "#6366f1"];

export function getContactInitials(name?: string): string {
  if (!name || !name.trim()) return "?";
  const parts = name.trim().split(" ").filter(Boolean);
  if (parts.length >= 2) {
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }
  return name.slice(0, 2).toUpperCase();
}

export function getContactAvatarColor(id?: string): string {
  if (!id) return AVATAR_COLORS[0];
  let hash = 0;
  for (let i = 0; i < id.length; i++) {
    hash = id.charCodeAt(i) + ((hash << 5) - hash);
  }
  return AVATAR_COLORS[Math.abs(hash) % AVATAR_COLORS.length];
}

interface ContactAvatarProps {
  id: string;
  name?: string;
  avatarUrl?: string;
  size?: number;
}

export function ContactAvatar({ id, name, avatarUrl, size = 36 }: ContactAvatarProps) {
  const initials = getContactInitials(name);
  const color = getContactAvatarColor(id);
  const dimension = `${size}px`;

  if (avatarUrl) {
    return (
      <img
        src={avatarUrl}
        alt={name || "Contact"}
        className="shrink-0 rounded-full border border-white/10 object-cover"
        style={{ width: dimension, height: dimension }}
      />
    );
  }

  return (
    <div
      className="flex shrink-0 items-center justify-center rounded-full font-bold text-white shadow"
      style={{ width: dimension, height: dimension, backgroundColor: color, fontSize: size * 0.38 }}
    >
      {initials}
    </div>
  );
}
