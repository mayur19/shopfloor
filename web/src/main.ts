import { api, ApiError } from "./api.js";
import { drawGantt } from "./gantt.js";

const $ = <T extends HTMLElement>(id: string) => {
  const el = document.getElementById(id);
  if (!el) {
    throw new Error(`missing element #${id}`);
  }
  return el as T;
};

function say(id: string, text: string, isError = false): void {
  const el = $(id);
  el.textContent = text;
  el.className = isError ? "error" : "";
}

function explain(e: unknown): string {
  if (e instanceof ApiError && e.status === 501) {
    return `Not built yet: ${e.message}`;
  }
  return e instanceof Error ? e.message : String(e);
}

function showView(name: string): void {
  document.querySelectorAll<HTMLElement>(".view").forEach((v) => v.classList.toggle("hidden", v.id !== name));
  document.querySelectorAll<HTMLButtonElement>("nav button").forEach((b) =>
    b.classList.toggle("active", b.dataset.view === name));
}

async function refreshGantt(): Promise<void> {
  const source = $<HTMLSelectElement>("source").value;
  const from = Number($<HTMLInputElement>("from").value) || 0;
  const to = from + (Number($<HTMLInputElement>("days").value) || 7) * 1440;
  say("gantt-status", "loading...");
  try {
    const data = source === "schedule"
      ? await api.schedule(0, from, to)
      : await api.planted(source.replace("planted-", ""), from, to, 60);
    drawGantt($<HTMLCanvasElement>("gantt-canvas"), data, from, to);
    say("gantt-status", `${data.rows.length} bars, planted makespan ${data.makespan} min`);
  } catch (e) {
    say("gantt-status", explain(e), true);
  }
}

async function init(): Promise<void> {
  document.querySelectorAll<HTMLButtonElement>("nav button").forEach((b) =>
    b.addEventListener("click", () => showView(b.dataset.view ?? "gantt")));
  try {
    const s = await api.summary();
    say("summary", `${s.profile}: ${s.plants} plants, ${s.machines} machines, ${s.operations} operations`);
    const sel = $<HTMLSelectElement>("source");
    sel.add(new Option("Live schedule (plant 0)", "schedule"));
    for (const p of s.planted) {
      sel.add(new Option(`Planted instance ${p}`, `planted-${p}`));
    }
    if (s.planted.length > 0) {
      sel.value = `planted-${s.planted[0]}`;
    }
    const scen = $<HTMLSelectElement>("scenario");
    for (const [id, machine, start, duration] of await api.breakdowns()) {
      scen.add(new Option(`#${id}: machine ${machine} down at ${start} for ${duration} min`, String(id)));
    }
  } catch (e) {
    say("summary", explain(e), true);
  }
  ["source", "from", "days"].forEach((id) => $(id).addEventListener("change", () => void refreshGantt()));
  $("replay").addEventListener("click", async () => {
    try {
      await api.replay(Number($<HTMLSelectElement>("scenario").value));
    } catch (e) {
      say("breakdown-status", explain(e), true);
    }
  });
  for (const [id, dir] of [["trace-back", "back"], ["trace-fwd", "forward"]] as const) {
    $(id).addEventListener("click", async () => {
      try {
        $("trace-out").textContent = JSON.stringify(await api.trace(Number($<HTMLInputElement>("batch").value), dir),
          null, 2);
      } catch (e) {
        say("trace-status", explain(e), true);
      }
    });
  }
  await refreshGantt();
}

void init();
