import type { GanttData } from "./api.js";

// Canvas Gantt. One row per machine, setups drawn hatched in front of the
// operation they prepare for, colour by product family. Drawing every
// rectangle each frame is fine for a few thousand rows; the full plant
// (5,000 machines, 2M operations) needs the tiled renderer in SF-803.

const ROW_H = 14;
const LABEL_W = 56;

function familyColour(f: number): string {
  const hue = (f * 47) % 360;
  return `hsl(${hue} 45% 62%)`;
}

export function drawGantt(canvas: HTMLCanvasElement, data: GanttData, from: number, to: number): void {
  const ctx = canvas.getContext("2d");
  if (!ctx) {
    return;
  }
  const height = Math.max(200, data.machines * ROW_H + 24);
  canvas.height = height;
  const width = canvas.width;
  const scale = (width - LABEL_W) / Math.max(1, to - from);
  const x = (t: number) => LABEL_W + (Math.max(from, Math.min(to, t)) - from) * scale;
  ctx.clearRect(0, 0, width, height);
  ctx.font = "10px system-ui";
  ctx.fillStyle = "#6b6a64";
  for (let m = 0; m < data.machines; m++) {
    ctx.fillText(`M${m}`, 4, 20 + m * ROW_H + 10);
  }
  for (let d = Math.ceil(from / 1440) * 1440; d < to; d += 1440) {
    ctx.strokeStyle = "#e4e2da";
    ctx.beginPath();
    ctx.moveTo(x(d), 16);
    ctx.lineTo(x(d), height);
    ctx.stroke();
    ctx.fillText(`day ${d / 1440}`, x(d) + 2, 12);
  }
  for (const [, machine, setupStart, start, end, family] of data.rows) {
    const y = 20 + machine * ROW_H;
    if (start > setupStart) {
      ctx.fillStyle = "#bdbab0";
      ctx.fillRect(x(setupStart), y + 3, x(start) - x(setupStart), ROW_H - 6);
    }
    ctx.fillStyle = familyColour(family);
    ctx.fillRect(x(start), y + 1, Math.max(1, x(end) - x(start)), ROW_H - 2);
  }
}
