import { Suspense } from "react";
import { ConversationsFeedPage } from "@/features/dashboard/contacts/conversations/conversations-feed-page";

export default function ContactsConversationsPage() {
  return (
    <Suspense fallback={null}>
      <ConversationsFeedPage />
    </Suspense>
  );
}
