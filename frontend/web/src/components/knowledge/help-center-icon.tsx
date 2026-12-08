import { createElement } from "react";
import {
  Bell,
  BookOpen,
  ChartBar,
  CreditCard,
  FileText,
  Folder,
  Globe,
  GraduationCap,
  Inbox,
  KeyRound,
  LifeBuoy,
  MessageCircle,
  Plug,
  Rocket,
  Settings,
  Shield,
  ShoppingCart,
  Smartphone,
  Sparkles,
  Truck,
  Users,
  Workflow,
  Wrench,
  Zap,
  type LucideIcon,
} from "lucide-react";

/**
 * Icons a Help Center collection can use. The key is what the knowledge service stores, so keys must stay
 * stable: rename the label or the component freely, never the key.
 */
export const HELP_CENTER_ICONS: { key: string; label: string; Icon: LucideIcon }[] = [
  { key: "rocket", label: "Getting started", Icon: Rocket },
  { key: "book-open", label: "Guides", Icon: BookOpen },
  { key: "settings", label: "Settings", Icon: Settings },
  { key: "users", label: "Team", Icon: Users },
  { key: "credit-card", label: "Billing", Icon: CreditCard },
  { key: "shield", label: "Security", Icon: Shield },
  { key: "key-round", label: "Account", Icon: KeyRound },
  { key: "message-circle", label: "Messaging", Icon: MessageCircle },
  { key: "inbox", label: "Inbox", Icon: Inbox },
  { key: "bell", label: "Notifications", Icon: Bell },
  { key: "plug", label: "Integrations", Icon: Plug },
  { key: "workflow", label: "Automation", Icon: Workflow },
  { key: "chart-bar", label: "Reports", Icon: ChartBar },
  { key: "smartphone", label: "Mobile", Icon: Smartphone },
  { key: "globe", label: "Website", Icon: Globe },
  { key: "zap", label: "Features", Icon: Zap },
  { key: "sparkles", label: "AI", Icon: Sparkles },
  { key: "wrench", label: "Troubleshooting", Icon: Wrench },
  { key: "life-buoy", label: "Support", Icon: LifeBuoy },
  { key: "file-text", label: "Policies", Icon: FileText },
  { key: "shopping-cart", label: "Orders", Icon: ShoppingCart },
  { key: "truck", label: "Shipping", Icon: Truck },
  { key: "graduation-cap", label: "Training", Icon: GraduationCap },
];

const ICONS_BY_KEY = new Map(HELP_CENTER_ICONS.map((item) => [item.key, item.Icon]));

/** A collection's icon; no key, or one this version does not know, shows a folder. */
export function HelpCenterIcon({ icon, className }: { icon?: string | null; className?: string }) {
  // Looked up from a fixed table, not created here: createElement keeps the hooks lint from flagging it.
  const component = (icon && ICONS_BY_KEY.get(icon)) || Folder;
  return createElement(component, { "aria-hidden": true, className, strokeWidth: 1.75 });
}
