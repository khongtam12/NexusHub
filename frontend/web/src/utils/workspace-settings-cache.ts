export function createWorkspaceSettingsCache<T>(maxAgeMs = 30_000) {
  const entries = new Map<string, { settings: T; updatedAt: number }>();
  const pending = new Map<string, Promise<T>>();
  const listeners = new Map<string, Set<() => void>>();

  function publish(key: string, settings: T) {
    entries.set(key, { settings, updatedAt: Date.now() });
    listeners.get(key)?.forEach((listener) => listener());
  }

  return {
    publish,
    get: (key: string) => entries.get(key)?.settings ?? null,
    subscribe(key: string, listener: () => void) {
      const subscribers = listeners.get(key) ?? new Set();
      listeners.set(key, subscribers);
      subscribers.add(listener);
      return () => {
        subscribers.delete(listener);
        if (!subscribers.size) listeners.delete(key);
      };
    },
    load(key: string, fetchSettings: () => Promise<T>): Promise<T> {
      const entry = entries.get(key);
      if (entry && Date.now() - entry.updatedAt < maxAgeMs) {
        return Promise.resolve(entry.settings);
      }
      const inFlight = pending.get(key);
      if (inFlight) return inFlight;

      const request = fetchSettings()
        .then((settings) => {
          const latest = entries.get(key);
          // A successful Save may have published newer settings during this GET.
          if (latest && latest !== entry) return latest.settings;
          publish(key, settings);
          return settings;
        })
        .finally(() => pending.delete(key));
      pending.set(key, request);
      return request;
    },
  };
}
