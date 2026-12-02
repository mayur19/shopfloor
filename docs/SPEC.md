# Shopfloor specification

This file says what a correct Shopfloor does. The validator, the reference replay and the answer files implement this spec, and the bars in section 8 are checked against it. If the code and this file disagree, one of them has a bug. Neither one wins by default.

## 1. Scope

Shopfloor schedules production for a group of plants and keeps the material history that lets any finished unit be traced back to the raw batches it was made from.

The full profile is the size every budget is written for:

| | |
|---|---|
| Plants | 40 |
| Machines | 5,000, in 10 to 18 work centres per plant |
| Operations | 2,000,000 (about 230,000 orders, 3 to 14 steps each) |
| Planning horizon | 12 weeks, with calendars running 4 weeks past it |
| Material movements | 50,000,000 (about 25 million batches, 20 million finished units) |
| Breakdown scenarios | 50 |

All data is generated from a seed (section 3). No real plant data is used anywhere.

## 2. Time

- **Unit:** time is a whole number of minutes.
- **Schedule clock:** minute 0 is Monday 00:00 of the first planning week.
- **History clock:** movement times count minutes from the start of the history. The history covers about three years and has its own clock.
- **Intervals:** an interval [a, b) contains a but not b.

## 3. Generated plants

`shopfloor gen --profile <name>` writes the plant model, the planted instances and the history. The file layouts are in [DATA.md](DATA.md). What the generator guarantees:

- **Calendars.** Each plant uses two or three of four shift patterns:
  - three shifts on weekdays, with 15-minute handover gaps;
  - two shifts Monday to Saturday;
  - around the clock;
  - one weekday shift with a lunch break.

  Each plant also has 2 to 4 holidays, which every pattern except around-the-clock observes. Each machine has up to three planned downtime windows.
- **Setup matrices.** Setups depend on the sequence: there is one matrix per work centre, indexed by family pair. The matrices are asymmetric, and about 30% of work centres contain *triangle violations* (going A→C costs more than A→B→C), so "always switch to the nearest family" is not safe.
- **Machine speed.** Each machine runs at 800 to 1,250 per mille of nominal speed. The processing time of operation o on machine m is `ceil(qty × unit_deci × 100 / speed_permille)` minutes.
- **Eligibility.** About 15% of routing steps may run only on a subset of their work centre's machines.
- **Non-interruptible steps.** About 15% of work centres run steps that cannot pause. The generator makes every such step fit inside the shortest shift of every machine it may use.
- **Load.** Unit times are scaled per work centre to a target utilisation between 45% and 75%, and one or two bottleneck work centres per plant run at 85%.
- **Materials.** The first step of every order consumes one raw material. Arrivals come in 4 to 10 deliveries. About 20% of materials are *tight*: total arrivals equal total demand exactly, so every unit matters.
- **Due dates.** An order's due date is its release plus its work content times a slack of 1.3 to 4.0. About 8% of orders are urgent, with a slack of 1.05 to 1.2.

### 3.1 Planted instances

A planted instance is built backwards:
1. Every machine is first packed with work back to back, with real setups between families and no idle time.
2. The pieces are then chained into orders whose precedence, lags and release dates the packing already satisfies.

The planted schedule is therefore valid, and its makespan is a known target. Planted instances use round-the-clock calendars and no materials, so they test sequencing quality on its own. The last planted instance of each profile is as large as the profile itself (2M operations at full scale).

## 4. Schedule validity

A schedule is a list of assignments `(op, machine, setupStart, start, end)`. The machine is set up during [setupStart, start) and processes during [start, end). A machine's *available minutes* are its calendar intervals minus its planned downtime, minus any breakdown being repaired (section 5). "Working minutes in [a, b)" counts only available minutes.

### 4.1 Rules

The validator (`Validator.java`) reports each rule below by the code in brackets.

1. **Every operation exactly once.** No operation is left out (`MISSING`) or listed twice (`DUPLICATE`), and no assignment names an operation (`UNKNOWN_OP`) or machine (`UNKNOWN_MACHINE`) that does not exist.
2. **Eligible machine** (`INELIGIBLE`). The machine belongs to the operation's work centre, and to its eligible subset if it has one.
3. **Ordered times** (`BAD_TIMES`). 0 ≤ setupStart ≤ start < end.
4. **Setup time** (`SETUP_TIME`). Sort the machine's assignments by setupStart. The working minutes in [setupStart, start) must equal `setup[previous family][this family]`, where the first assignment's previous family is the machine's initial family.
5. **Processing time** (`PROC_TIME`). The working minutes in [start, end) must equal the processing time on that machine.
6. **Non-interruptible steps** (`NOT_CONTIGUOUS`). For these steps, [start, end) lies inside a single available interval. The setup may still span a break.
7. **No double booking** (`DOUBLE_BOOKED`). On each machine the intervals [setupStart, end) do not overlap.
8. **Precedence and lags** (`PRECEDENCE`). A step starts no earlier than its predecessor's end plus the predecessor's `lag_after` in calendar minutes. The setup may begin before the predecessor ends: the machine can be prepared while the part is still elsewhere.
9. **Release** (`RELEASE`). The first step starts no earlier than the order's release.
10. **Material** (`MATERIAL`). For every material and every minute t, the material consumed by steps starting at or before t is no more than what has arrived by t. Each step consumes `qty × material_per_unit` at its start.
11. **Calendar end** (`HORIZON`). Every end ≤ calendarEnd.

### 4.2 Figures

The validator also reports:
- **makespan:** the latest end;
- **weighted tardiness:** the sum over orders of priority × minutes late;
- **late orders:** the number of orders that finish late;
- **setup minutes:** the total of all setups;
- **moved operations:** for repairs only (section 5).

### 4.3 Worked example

Fixture `01-valid` contains one calendar, two work centres, three machines and two orders, with all numbers chosen so they can be checked by hand:

- **Calendar:** [0, 480) and [540, 1020).
- **Work centre 0:** two families, setups `[[5, 30], [45, 0]]`.
- **Work centre 1:** one family, setup 10, steps cannot pause.
- **Machine M0:** work centre 0, speed 1000, initial family 0.
- **Machine M1:** work centre 0, speed 1250, initial family 1.
- **Machine M2:** work centre 1, speed 800.
- **Order 0:** quantity 10, due 400, priority 2.
  - Op 0: work centre 0, family 1, 3.0 minutes a unit, 15-minute lag, 5 units of material a unit.
  - Op 1: work centre 1, 6.0 minutes a unit.
- **Order 1:** quantity 4, released at 100, due 300.
  - Op 2: work centre 0, family 0, 2.5 minutes a unit, 10 units of material a unit.
  - Op 3: work centre 0, family 1, 5.0 minutes a unit, M1 only.
- **Material:** 100 units arrive at 0 and 100 more at 600.

The valid schedule and why each line holds:

| op | machine | setup | start | end | check |
|---|---|---|---|---|---|
| 0 | M0 | 0 | 30 | 60 | family 0→1 needs 30; 10 × 30 × 100 / 1000 = 30 |
| 1 | M2 | 65 | 75 | 150 | starts at 60 + 15; setup 10; 10 × 60 × 100 / 800 = 75, inside one shift |
| 2 | M0 | 60 | 105 | 115 | family 1→0 needs 45; released at 100; material 50 + 40 ≤ 100 |
| 3 | M1 | 115 | 115 | 131 | same family, no setup; 4 × 50 × 100 / 1250 = 16 |

Makespan is 150 and weighted tardiness is 0. Setup minutes are 30 + 45 + 10 + 0 = 85. The other 19 fixtures each break or bend one rule; the arithmetic is in each file's `note`.

## 5. Breakdowns and repairs

Machine m stops at minute t for d minutes. Given the running schedule S0, a repair S1 is valid when:

1. **Valid schedule.** S1 is valid under section 4, with [t, t + d) removed from m's available minutes.
2. **Frozen work stays put** (`FROZEN_CHANGED`). Every assignment of S0 that is *frozen* appears unchanged in S1. Frozen means:
   - on any machine other than m: processing started before t (start < t);
   - on m itself: the assignment had already ended (end ≤ t).
3. **Nothing new before the breakdown** (`BEFORE_BREAKDOWN`). Every other assignment has setupStart ≥ t in S1.

What this means in practice:
- An operation that was processing on m at t restarts from zero, on m after the outage or on another machine. Its partial run is lost.
- A setup that had begun but whose processing had not started is lost too, and the operation may move.

The "moved operations" figure counts unfrozen operations whose machine or start changed.

## 6. Scheduler objectives

A schedule must first be valid. Among valid schedules, in this order:

1. lower weighted tardiness;
2. fewer setup minutes on bottleneck work centres;
3. lower makespan.

For repairs, fewer moved operations also counts, ranked just after weighted tardiness. The scheduler must be deterministic for a given model and seed (SF-315).

## 7. Material history

### 7.1 Movements

The movement kinds are listed in `MovementType.java`, and the columns are explained in [DATA.md](DATA.md).

- **Two orders.** Every movement has a posting sequence number and an effective time, and the two orders disagree for about 2% of rows (late postings).
- **Effect on on-hand.** Each kind changes the on-hand quantity of a batch as follows:

| kind | effect |
|---|---|
| RECEIVE, PRODUCE | + qty on batch |
| ISSUE, SCRAP, SHIP | − qty on batch |
| ADJUST | + signed qty on batch |
| SPLIT, MERGE | + qty on batch, − qty on `from` |
| TRANSFER | location change only |
| REVERSAL | cancels the movement it names entirely, as if that movement never existed |

### 7.2 Balance

The generator guarantees, and the history store must preserve:
- in effective-time order (ties broken by sequence number), no batch ever goes below zero;
- every batch's final on-hand is known exactly.

The balance summary has four parts:
- **digest:** the sum over all batches of `term(batch, onHand)`, where `term` is defined in `Fnv.java`;
- **on-hand total:** the total on-hand across all batches;
- **non-zero batches:** the number of batches with a non-zero on-hand;
- **per material:** the total on-hand per material.

### 7.3 Genealogy

Batch P is a parent of batch C when any of the following holds and the movements involved are not reversed:
- P was issued to an order that produced C;
- C was split from P;
- P was merged into C.

The raw batches of C are the RECEIVE batches among C's ancestors. Finished units have material codes of 200,000 and above.

Genealogy crosses tree boundaries in two ways: through remnants (leftovers merged into a later lot at the same plant) and through raw batches shared by about 25 lots. A wrong issue that was reversed must not appear in any trace.

### 7.4 As-of on-hand

The on-hand of batch b at time T counts every movement on b with effective time ≤ T, in any posting order, with reversals applied.

## 8. Bars

`shopfloor bars --data data/<profile>` runs all of these:

| bar | what passes |
|---|---|
| V0 | every hand-worked validator fixture gives exactly its expected counts and figures |
| S1 | the scheduler's schedule for the profile has zero violations |
| P1 | for every planted instance, the scheduler's schedule is valid and its makespan ≤ 1.03 × the planted makespan |
| R1 | for every breakdown scenario, the repair is valid against the baseline (section 5) and was produced in under 5 s |
| H1 | backward trace: `rawOf` equals the sampled answer exactly, for every sampled unit |
| H2 | forward trace: `unitsFrom` equals the sampled count, for every sampled raw batch |
| H3 | as-of: `onHandAsOf` equals every sampled probe |
| H4 | balance: `balance()` equals the summary exactly |
| H5 | every unit traced: the unit count, pair count and digest over all ~20M units are equal |

Time budgets are in [bench/budgets.json](../bench/budgets.json). A budget counts only on the full profile, on the 4-core target, with correct output.

## 9. HTTP API

The server binds to 127.0.0.1 only. Errors look like `{"error": {"code", "message"}}`, and anything unbuilt answers 501 with the task id in the message.

| method and path | status |
|---|---|
| GET /api/summary | built: profile, counts, last bars, planted instances |
| GET /api/machines?plant= | built |
| GET /api/breakdowns | built |
| GET /api/planted/{nn}?from&to&rows | built: planted schedule bars, used by the Gantt until the scheduler exists |
| GET /api/schedule?plant&from&to | SF-701 |
| POST /api/breakdowns/{n}/replay | SF-702 |
| GET /api/trace/{back,forward}/{batch} | SF-703 |
