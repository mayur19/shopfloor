package shopfloor.schedule;

/**
 * Where and when one operation runs. The machine is being set up during
 * [setupStart, start) and processes during [start, end). Both spans count
 * only the machine's working minutes, so they may stretch over breaks.
 */
public record Assignment(int op, int machine, int setupStart, int start, int end) {
}
