export {};

declare global {
  interface GoogleCredentialResponse {
    credential: string;
    select_by?: string;
  }

  interface GoogleIdConfiguration {
    client_id: string;
    callback: (response: GoogleCredentialResponse) => void;
    auto_select?: boolean;
    cancel_on_tap_outside?: boolean;
    use_fedcm_for_prompt?: boolean;
  }

  interface GoogleAccountsId {
    initialize: (config: GoogleIdConfiguration) => void;
    prompt: (momentListener?: (notification: unknown) => void) => void;
    renderButton: (parent: HTMLElement, options: Record<string, unknown>) => void;
    cancel: () => void;
  }

  interface Window {
    google?: {
      accounts: {
        id: GoogleAccountsId;
      };
    };
  }
}
