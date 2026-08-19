const AVATAR_COLORS = ["#3b82f6", "#8b5cf6", "#ec4899", "#f97316", "#10b981", "#6366f1"];

function getCompanyInitials(name?: string): string {
  if (!name || !name.trim()) return "?";
  return name.trim().slice(0, 2).toUpperCase();
}

function getCompanyAvatarColor(id?: string): string {
  if (!id) return AVATAR_COLORS[0];
  let hash = 0;
  for (let i = 0; i < id.length; i++) {
    hash = id.charCodeAt(i) + ((hash << 5) - hash);
  }
  return AVATAR_COLORS[Math.abs(hash) % AVATAR_COLORS.length];
}

interface CompanyAvatarProps {
  id: string;
  name?: string;
  size?: number;
}

export function CompanyAvatar({ id, name, size = 36 }: CompanyAvatarProps) {
  const initials = getCompanyInitials(name);
  const color = getCompanyAvatarColor(id);
  const dimension = `${size}px`;

  return (
    <div
      className="flex shrink-0 items-center justify-center rounded-lg font-bold text-white shadow"
      style={{ width: dimension, height: dimension, backgroundColor: color, fontSize: size * 0.38 }}
    >
      {initials}
    </div>
  );
}
