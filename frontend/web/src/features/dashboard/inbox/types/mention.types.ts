export interface MentionableAgent {
  id: string;
  name: string;
  email?: string;
  avatarUrl?: string;
  role?: string;
  teams?: string[];
}

export interface MentionRange {
  start: number;
  end: number;
  query: string;
}

