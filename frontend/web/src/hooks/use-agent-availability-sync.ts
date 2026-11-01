"use client";

import { useEffect } from "react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useAgentAvailabilityStore } from "@/stores/agent-availability-store";

const IDLE_MS = 15 * 60 * 1000;
const ACTIVITY_EVENTS = ["mousemove", "keydown", "click", "scroll", "touchstart"] as const;

export function useAgentAvailabilitySync(enabled: boolean) {
  const tenantId = useActiveWorkspace();

  useEffect(() => {
    if (!enabled || !tenantId) return;
    const { refresh } = useAgentAvailabilityStore.getState();
    useAgentAvailabilityStore.setState({ awayBecauseIdle: false });
    refresh();

    const handleFocus = () => {
      useAgentAvailabilityStore.getState().refresh();
    };
    window.addEventListener("focus", handleFocus);
    return () => window.removeEventListener("focus", handleFocus);
  }, [enabled, tenantId]);

  useEffect(() => {
    if (!enabled || !tenantId) return;
    let timer: ReturnType<typeof setTimeout>;

    const goIdle = () => {
      const { status, updating, setAway } = useAgentAvailabilityStore.getState();
      if (status !== "AWAY" && !updating) {
        setAway(true, { idle: true });
      }
    };

    const markActive = () => {
      clearTimeout(timer);
      timer = setTimeout(goIdle, IDLE_MS);
      const { awayBecauseIdle, updating, setAway } = useAgentAvailabilityStore.getState();
      if (awayBecauseIdle && !updating) {
        setAway(false);
      }
    };

    ACTIVITY_EVENTS.forEach((event) => window.addEventListener(event, markActive));
    timer = setTimeout(goIdle, IDLE_MS);

    return () => {
      clearTimeout(timer);
      ACTIVITY_EVENTS.forEach((event) => window.removeEventListener(event, markActive));
    };
  }, [enabled, tenantId]);
}
