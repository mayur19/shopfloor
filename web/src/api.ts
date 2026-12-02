// Thin wrappers over the HTTP API (docs/SPEC.md section 9).

export interface Summary {
  profile: string;
  plants: number;
  machines: number;
  orders: number;
  operations: number;
  horizon: number;
  planted: string[];
}

/** [op, machine, setupStart, start, end, family, order] */
export type Row = [number, number, number, number, number, number, number];

export interface GanttData {
  machines: number;
  makespan: number;
  rows: Row[];
}

export class ApiError extends Error {
  constructor(readonly status: number, readonly code: string, message: string) {
    super(message);
  }
}

async function call<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(path, init);
  const body = await res.json().catch(() => ({}));
  if (!res.ok) {
    const e = (body as { error?: { code: string; message: string } }).error;
    throw new ApiError(res.status, e?.code ?? "HTTP", e?.message ?? `request failed with ${res.status}`);
  }
  return body as T;
}

export const api = {
  summary: () => call<Summary>("/api/summary"),
  planted: (instance: string, from: number, to: number, rows: number) =>
    call<GanttData>(`/api/planted/${encodeURIComponent(instance)}?from=${from}&to=${to}&rows=${rows}`),
  schedule: (plant: number, from: number, to: number) =>
    call<GanttData>(`/api/schedule?plant=${plant}&from=${from}&to=${to}`),
  breakdowns: () => call<number[][]>("/api/breakdowns"),
  replay: (scenario: number) => call<unknown>(`/api/breakdowns/${scenario}/replay`, { method: "POST" }),
  trace: (batch: number, direction: "back" | "forward") => call<unknown>(`/api/trace/${direction}/${batch}`),
};
