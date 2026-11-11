"use client";

import { useEffect, useState } from "react";
import { macroService, type MacroVariable } from "@/services/macro.service";

// Danh sách biến cố định phía backend, chỉ cần tải một lần cho cả phiên.
let cache: MacroVariable[] | null = null;
let inflight: Promise<MacroVariable[]> | null = null;

function loadVariables(): Promise<MacroVariable[]> {
  if (cache) return Promise.resolve(cache);
  if (!inflight) {
    inflight = macroService
      .listVariables()
      .then((variables) => {
        cache = variables;
        return variables;
      })
      .finally(() => {
        inflight = null;
      });
  }
  return inflight;
}

export function useMacroVariables() {
  const [variables, setVariables] = useState<MacroVariable[] | null>(cache);
  const [error, setError] = useState<unknown>(null);

  useEffect(() => {
    if (cache) return;
    let cancelled = false;
    loadVariables()
      .then((result) => {
        if (!cancelled) setVariables(result);
      })
      .catch((err) => {
        if (!cancelled) setError(err);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return { variables: variables ?? [], loaded: variables !== null, error };
}
