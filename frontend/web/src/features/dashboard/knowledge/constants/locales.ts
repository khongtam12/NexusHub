// B1.5 (knowledge-b1-backend-prep-plan-v0.1.md §6.2) -- the SINGLE list of
// languages shared by the editor (content-metadata-panel.tsx), the filter
// (content-filters.tsx) and every future translation screen. The backend keeps
// `locale` as a free-form String (no enum -- see the doc above for why), so
// adding a new language here is enough; nothing needs to change in the backend
// or in any component reading this constant.
// Multi-language articles (translations, locale picker/filter/label) are not
// finished: every locale-related control in the dashboard is hidden while this
// is false. Flip to true to bring them all back.
export const KNOWLEDGE_LOCALE_UI_ENABLED = false;

export interface KnowledgeLocaleOption {
  value: string;
  label: string;
}

export const KNOWLEDGE_LOCALES: KnowledgeLocaleOption[] = [
  { value: "vi", label: "Vietnamese (vi)" },
  { value: "en", label: "English (en)" },
];
