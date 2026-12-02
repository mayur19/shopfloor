# Tasks
Everything that is not built yet, grouped into milestones. Sizes are rough relative effort: S is a small, contained change; M touches a few files and needs its own tests; L is a subsystem or a hard algorithm; XL is a large subsystem that will need several rounds of design and measurement.
Every stub in the code throws `NotImplemented` with one of these ids, and a test fails if the code names an id that is not in this file. Bars and budgets are defined in [SPEC.md](SPEC.md) and [bench/budgets.json](../bench/budgets.json).
Nothing here is done unless its *Done when* line holds on the full profile where it mentions one.

**155 tasks:** 8 S, 86 M, 53 L, 8 XL.

| Milestone | Tasks |
|---|---|
| M1. Data generation and ground truth | 21 |
| M2. Plant model and core infrastructure | 12 |
| M3. Finite-capacity scheduler | 37 |
| M4. Breakdown rescheduling | 16 |
| M5. History store | 14 |
| M6. Trace and balance queries | 14 |
| M7. HTTP API | 10 |
| M8. Planner screens | 12 |
| M9. Benchmarks and target runs | 9 |
| M10. Product features | 10 |

## M1. Data generation and ground truth

The generators are the bars. Everything here makes the generated plants and histories harder, better documented or easier to check, without ever weakening a pinned answer silently.

### SF-101 Generator manifest for the planted instances (M)

planted/NN/planted.json holds only the makespan. Add the per-machine planted end times, the setup total and the seed, and check all of them on load.

*Done when:* Loading a planted instance whose files were edited by hand fails with a clear message.

### SF-102 Multi-material first steps (M)

Real routings consume two or three materials at the first step, and some later steps consume packaging. Extend Operation to a list of (material, per unit) and the validator's material sweep to match.

*Done when:* Fixture 21 (two materials, one short) and fixture 22 (packaging at step 3) pass; tiny digests are re-pinned in one commit that explains why.

### SF-103 Alternative routings (L)

About a tenth of products should offer a second routing (different work centres, different times). The scheduler then also picks the routing. Model it, generate it, write it to operations.tsv and validate that each order uses exactly one routing completely.

*Done when:* Validator rejects mixed routings; three new fixtures cover it.

### SF-104 Secondary resources (tools and crews) (M)

Some steps need a tool (moulds, dies) or a qualified crew that is shared between machines. Generate a pool per plant and add a TOOL_CONFLICT rule to the validator.

*Done when:* A schedule that books one mould on two presses at once is rejected; fixtures cover overlap and handover.

### SF-105 Minimum and maximum lags (M)

Add maximum lags (a part must enter the oven within 30 minutes of washing) alongside the minimum transfer lags. Validator rule MAX_LAG.

*Done when:* Fixtures for both sides of the window; generator emits maximum lags on about 3% of steps.

### SF-106 Batching machines (M)

Ovens and furnaces process several orders of the same family together. Generate batch capacity per machine type and let the validator accept co-located assignments that share start and end on a batching machine.

*Done when:* Fixtures: a valid oven load, an overfilled load, a mixed-family load.

### SF-107 Breakdown scenarios aimed at bottlenecks (S)

breakdowns.tsv picks machines uniformly. Weight the choice towards the busiest work centres so the repair bar exercises the hard cases, and record the expected number of affected operations.

*Done when:* At least half of the full profile's scenarios hit a work centre above 80% load.

### SF-108 Generator statistics report (M)

`shopfloor gen` prints counts only. Write data/<profile>/model/stats.json with load per work centre, setup matrix statistics, triangle violations, tight materials and non-interruptible share.

*Done when:* README numbers can be quoted from stats.json and a test checks the file against the model.

### SF-109 Known-optimum instances (L)

Planted instances give a feasible target, not an optimum. Generate small instances (two to four machines, up to 40 operations) whose optimum is proved by an exhaustive search committed alongside, so scheduler quality can be checked exactly where it can be.

*Done when:* 40 instances with certified optimal weighted tardiness; a test re-proves five of them in under a minute.

### SF-110 Parallel plant generation (M)

Plants are generated from independent streams but sequentially. Generate them on four threads and write files in plant order so digests do not change.

*Done when:* Full model generation is at least 2.5 times faster on four cores with identical digests.

### SF-111 Streaming movement writer (M)

MovementGenerator keeps a whole tree and the per-raw arrays in memory and writes gzip on one thread. Split compression onto a second thread and keep memory under 2 GiB at 50M movements.

*Done when:* Full history generation stays under 1 GiB of heap with the same digest.

### SF-112 Cross-plant transfers of raw batches (L)

Raw batches never move between plants. Add inter-plant raw transfers with partial quantities (a raw batch split across two warehouses), which forces the history store to track location per quantity.

*Done when:* Reference replay and answer file agree at small scale; new as-of samples cover split locations.

### SF-113 Rework loops in genealogy (M)

Add rework: a finished unit fails inspection, is issued back into a repair order and comes out under the same serial. Genealogy gains a cycle in batch ids over time that the trace must handle.

*Done when:* Answer file includes rework units and the replay agrees.

### SF-114 Backdated corrections (M)

Today a late posting keeps its correct effective time. Add corrections that are posted months later with an effective time inside a closed period, which moves as-of answers for old dates.

*Done when:* As-of samples include at least 200 probes affected by a backdated correction.

### SF-115 Answer file schema check (S)

Answers.read trusts its input. Validate counts, sortedness of raw lists and digest formats, and report the first bad field.

*Done when:* A truncated or hand-edited answers.json fails with the field name.

### SF-116 History statistics (M)

Write history/stats.json: movement mix by type, trees, remnant merges, reversals, late postings, closure size distribution.

*Done when:* Test checks stats against a recount of the tiny file.

### SF-117 Second history layout: plant-partitioned files (L)

Real exports arrive per plant. Add an option to write one file per plant with interleaved posting order and require ingest to merge them by sequence number.

*Done when:* Ingest of the partitioned layout gives the same answers as the single file.

### SF-119 Validator mutation testing at scale (L)

Take planted schedules of up to 2M operations, apply single known mutations (shift, swap, wrong machine, drop, duplicate, shorten) and check the validator reports exactly the expected violation counts for each mutation type.

*Done when:* 10,000 mutations across all planted sizes, every count exact.

### SF-120 Independent brute-force validator (L)

A second validator written differently (minute-by-minute arrays per machine and material) for instances up to 50 machines and 20,000 minutes, compared with the main validator on random and mutated schedules.

*Done when:* No disagreement on 100,000 random schedules.

### SF-121 Extend the hand-worked fixtures (M)

Every rule added by later tasks (tools, batching, maximum lags, alternative routings, frozen windows) gets hand-worked fixtures with the arithmetic written in the note.

*Done when:* At least 60 fixtures, all passing.

### SF-118 Seed sweep in CI (S)

Run tiny generation plus reference replay for 20 seeds to catch generator bugs that only some seeds hit.

*Done when:* A make target runs the sweep in under two minutes.

## M2. Plant model and core infrastructure

Loading, indexing and representing two million operations efficiently. The scheduler and the API both stand on this.

### SF-201 Columnar operation storage (M)

PlantModel holds 2M Operation records with boxed arrays. Move operations to parallel primitive arrays (type, family, unit, lag, flags, eligibility offsets) behind the same accessors.

*Done when:* Heap after loading the full model drops below 400 MiB and all tests pass unchanged.

### SF-202 Eligibility index (M)

Build per work centre a bitset of machines and per operation an index into shared eligibility lists, so 'which machines can run this' is O(1).

*Done when:* Microbenchmark: 10M eligibility lookups under 100 ms.

### SF-203 Calendar arithmetic library (L)

The scheduler needs 'earliest end if I start setup at t', 'latest start to finish by d', 'next contiguous window of length n' on every machine, including breakdown overlays. Write it with exhaustive tests against brute force over minute arrays.

*Done when:* Property tests over 10,000 random calendars agree with the brute-force version.

### SF-204 Setup matrix analysis (M)

Precompute per work centre the cheapest family-to-family path (triangle-violating pairs make the direct setup worse), lower bounds per family and clusterings used by sequencing heuristics.

*Done when:* Shortest-path matrix equals Floyd-Warshall on every generated matrix.

### SF-205 Binary model snapshot (L)

Loading TSV takes about a second at full scale (budget B04 is 400 ms). Write a versioned binary snapshot next to the TSV files, memory-map it on start and fall back to TSV when it is missing or stale.

*Done when:* B04 met on the target; snapshot digest is checked on load.

### SF-206 Model diff (M)

Planners change orders between runs. Compute a diff between two model versions (new, cancelled, changed orders, calendar edits) for the rescheduler to consume.

*Done when:* Diff of two generated variants matches the edit script that produced them.

### SF-207 Order and calendar edit API in the model (M)

PlantModel is immutable. Add a copy-on-write builder for edits (cancel order, change quantity, add downtime) that shares untouched arrays.

*Done when:* Applying 1,000 edits to the full model takes under 200 ms and leaves the original intact.

### SF-208 Load figures per work centre (M)

Compute capacity, demand, utilisation and bottleneck ranking per work centre and week, used by the scheduler and shown in the UI.

*Done when:* Figures match stats.json from SF-108.

### SF-209 Model validation on load (S)

ModelIo.read checks dense ids only. Add checks for unknown types in eligibility lists, negative quantities, overlapping calendar intervals and orders longer than the routing limit.

*Done when:* Each check has a broken fixture model that fails with a line number.

### SF-210 Schedule store (M)

Schedules are TSV files. Add a compact binary schedule format with a version header, plus loading of the last good schedule per plant.

*Done when:* A full schedule round-trips in under 300 ms.

### SF-211 Parallel validator memory (M)

The validator copies assignment lists per machine. Make it allocation-light so it can run after every scheduler iteration.

*Done when:* Validating a full schedule allocates under 200 MiB.

### SF-212 Explain a violation (L)

Given a violation, produce a human explanation with the numbers (needed by the UI and by anyone debugging the scheduler): which calendar minutes counted, which predecessor, which arrivals.

*Done when:* Every fixture's violation gets an explanation that names the same numbers as the fixture note.

## M3. Finite-capacity scheduler

The core. Two million operations, sequence-dependent setups, fragmented calendars, material arrivals and transfer lags, valid by construction and good by the KPIs.

### SF-301 Scheduler skeleton and plant partitioning (XL)

Replace the stub with a scheduler that splits the problem by plant (plants share nothing), runs plants on a four-thread pool and stitches the result. Inside a plant start with a correct serial schedule-generation scheme: dispatch operations in priority order onto the earliest feasible slot.

*Done when:* S1 passes on tiny and small: zero violations from the validator.

### SF-302 Earliest feasible slot search (L)

For an operation and a machine, find the earliest setup start such that setup and processing fit the calendar (contiguous when required), the machine is free, predecessors and lags are respected and material is available. Gaps between booked operations must be reusable (insertion, not append-only).

*Done when:* Slot search agrees with a brute-force minute scan on 100,000 random cases.

### SF-303 Machine timeline structure (L)

A per-machine structure holding booked intervals with family state, supporting insert, remove, gap query and 'setup needed if inserted here' including the change to the following operation's setup.

*Done when:* Randomised tests against a sorted list; 1M operations inserted in under 2 s.

### SF-304 Material reservation timeline (L)

Track cumulative arrivals and reservations per material so the slot search can ask 'earliest time q more units are free' in logarithmic time, and so removing an operation releases its reservation.

*Done when:* Matches the validator's sweep on every generated model.

### SF-305 Dispatch rules (M)

Implement and compare EDD, weighted minimum slack, ATC (apparent tardiness cost) with setup awareness, and critical ratio for choosing the next operation.

*Done when:* A report over small and medium shows weighted tardiness and setup minutes per rule.

### SF-306 Setup-aware sequencing on bottlenecks (L)

On machines above 80% load, group operations by family into campaigns and order campaigns using the shortest-path setup matrix (SF-204), without breaking due dates beyond a tolerance.

*Done when:* Total setup minutes on bottlenecks drop at least 25% against plain ATC on medium.

### SF-307 Bottleneck-first decomposition (XL)

Schedule the bottleneck work centres first (shifting-bottleneck style), derive release and due windows for upstream and downstream operations, then schedule the rest. Iterate until no improvement.

*Done when:* P1 passes on all planted instances up to 100k operations.

### SF-308 Local search improvement (L)

After construction, improve with moves that keep validity: swap adjacent operations on a machine, move an operation to another eligible machine, reorder campaigns. Use incremental evaluation of tardiness and setups.

*Done when:* Weighted tardiness on medium improves at least 15% over construction alone within the time budget.

### SF-309 Incremental schedule evaluation (L)

Evaluating a move must not re-time the whole plant. Propagate start-time changes forward through machine and order successors only as far as they reach.

*Done when:* Move evaluation p95 under 50 microseconds on medium.

### SF-310 Non-interruptible placement (M)

Non-interruptible steps must find a single open interval long enough; machines with lunch breaks often have none early in the day. Handle these first in the slot search and test the corner where only weekend-free machines qualify.

*Done when:* No NOT_CONTIGUOUS violation in any generated profile.

### SF-311 Transfer lags and release dates (M)

Respect minimum lags between steps and order release dates when picking slots, including lags that push work over a weekend.

*Done when:* No PRECEDENCE or RELEASE violation on any profile.

### SF-312 Tight materials (M)

About 20% of materials arrive exactly to demand. Make the scheduler reserve material in due-date order so a late urgent order is not starved by an early non-urgent one.

*Done when:* A dedicated generated case shows weighted tardiness lower than first-come reservation.

### SF-313 Planted instance tuning (L)

Planted instances are perfectly packed with no idle time. Tune the construction and local search until every planted instance is within 3% of its planted makespan (bar P1).

*Done when:* P1: 20/20 at full.

### SF-314 Lower bounds (M)

Compute per plant lower bounds on makespan and weighted tardiness (machine load, longest routing, release plus processing) and report the gap of every schedule.

*Done when:* Bounds are never above the planted makespan; report printed by `bars`.

### SF-315 Deterministic scheduling (M)

Same model and seed must give the same schedule byte for byte regardless of thread timing.

*Done when:* Ten runs on medium give identical schedule digests.

### SF-316 Time-limited runs (M)

Accept a wall-clock limit and return the best valid schedule found so far; construction alone must always finish inside the limit.

*Done when:* With a 10 s limit on full, a valid schedule is returned in under 11 s.

### SF-317 Overload handling (L)

When demand exceeds capacity before the calendar end, decide which orders slip past the horizon (by priority and due date), report them, and still validate (HORIZON violations only for orders the planner accepted to slip).

*Done when:* A generated overload case produces a valid schedule plus a slip list matching the priority rule.

### SF-318 Frozen window (M)

Planners freeze the next shift: operations starting inside a window stay as they were in the previous schedule. Support a frozen window when re-scheduling the whole plant.

*Done when:* Validator check: frozen operations unchanged; new fixture.

### SF-319 Pegging (M)

Keep for each order the reason it is late (which machine, which material, which predecessor) so the UI can explain tardiness.

*Done when:* Every late order on small has a non-empty, correct reason.

### SF-320 Multi-objective weights (L)

Expose weights for tardiness, setups, makespan and work-in-progress, and show the effect of each on medium.

*Done when:* A sweep of five weight settings produces five valid schedules with a monotone trade-off curve.

### SF-321 Scheduler progress events (M)

Report progress (operations placed, current KPIs) so the API can stream it to the UI.

*Done when:* Events arrive at least once per second during a full run.

### SF-322 Rolling horizon (L)

Schedule the first two weeks in detail and the rest coarsely, then roll forward, so a re-run after a day's changes is cheap.

*Done when:* Rolling and full runs agree on the first two weeks within 2% on weighted tardiness.

### SF-323 Order splitting (L)

Large orders may split across parallel machines of a work centre (two halves on two lathes). Add split rules to the model, validator and scheduler.

*Done when:* Validator rules and fixtures; scheduler uses splits on medium and lowers tardiness.

### SF-324 Overlapping steps (send-ahead) (L)

Allow the next step to start once a transfer batch of the previous step is done instead of waiting for the whole order.

*Done when:* New precedence rule in SPEC, validator and fixtures; scheduler uses it.

### SF-325 Flexible maintenance windows (M)

Planned maintenance that may move within a window; the scheduler places it.

*Done when:* Generated windows always placed inside their limits, validated.

### SF-326 Setup crews (M)

Each plant has a limited number of setup crews, so only k setups can run at once. Model, validate and schedule.

*Done when:* No more than k simultaneous setups in any schedule; fixtures.

### SF-327 Due-date quoting (L)

For a new order, quote the earliest due date that can be met without making any accepted order later, in under a second at full scale.

*Done when:* Quoted dates are met when the order is then inserted and scheduled.

### SF-328 Time-window propagation (L)

Propagate earliest-start and latest-finish windows through routings, lags, calendars and releases before construction, and use them to prune slot searches.

*Done when:* Windows are never violated by valid planted schedules; search effort on medium drops at least 30%.

### SF-329 Large neighbourhood search (XL)

Repeatedly free a neighbourhood (a machine and its time window, an order family, a material) and rebuild it optimally or near-optimally, keeping the rest fixed.

*Done when:* Medium weighted tardiness improves a further 10% over SF-308 within the B01 budget scaled to medium.

### SF-333 Known-optimum check (M)

Run the scheduler on the certified-optimal instances from SF-109 and report the gap.

*Done when:* Average gap under 1%, worst under 5%.

### SF-334 Initial machine state from history (M)

Use the last family run on each machine (from the history) instead of the generated initial family.

*Done when:* Validator uses the same initial state; fixtures cover it.

### SF-335 Spill past the horizon (M)

Work that cannot finish inside the horizon may use the four spill weeks of calendar; report it separately from on-time work.

*Done when:* Spill report on an overloaded generated case matches validator end times.

### SF-330 Full-scale performance (XL)

Profile and optimise the scheduler until all 40 plants schedule within budget B01 on four cores: allocation-free inner loops, primitive collections, cache-friendly timelines, work stealing across plants of different sizes.

*Done when:* B01 met on the target with a valid schedule.

### SF-331 Memory budget (L)

Fit the full run in a 6 GiB heap (budget B06): compact timelines, no per-operation objects in hot structures, streamed output.

*Done when:* B06 met.

### SF-332 Scheduler regression suite (M)

Record KPIs for every profile and planted instance and fail CI when a change makes weighted tardiness or setups worse by more than 2% without a note.

*Done when:* make target compares against committed KPIs.

### SF-340 Incremental validation (L)

The Gantt lets planners drag an operation. Re-validate only what the move can affect (two machines, the order's neighbours, the material) and return the same report a full validation would (budget B05).

*Done when:* 1,000 random moves: incremental and full reports are identical; B05 met.

### SF-341 Drag-and-drop move service (M)

Given a requested move, snap it to the earliest valid slot on the target machine, re-time affected operations and return the change set.

*Done when:* Moves that cannot be made valid are refused with the reason.

## M4. Breakdown rescheduling

A machine stops; within five seconds the plant needs a repaired schedule that keeps started work where it is and disturbs as little else as possible.

### SF-401 Repair engine (XL)

Replace the Rescheduler stub. Freeze work per SPEC section 5, restart the interrupted operation, find every operation transitively affected (same machine, order successors, material competitors) and re-place only those, using the scheduler's timelines.

*Done when:* R1 passes on tiny and small: every scenario valid against its baseline.

### SF-402 Affected-set computation (L)

Compute the set of operations whose current slot is no longer feasible after the breakdown, plus those that could improve, without touching the rest of the plant.

*Done when:* On medium the affected set is under 5% of the plant's operations on average and contains every operation the validator would reject.

### SF-403 Right-shift and reroute moves (L)

Two repair strategies: shift affected work right on the same machine, or reroute to another eligible machine. Choose per operation by the KPI change.

*Done when:* Report comparing both on all scenarios; chosen mix beats each alone.

### SF-404 Interrupted operation restart (M)

The operation running at the breakdown restarts from zero; its setup is lost. Model scrap of the partial run in KPIs and re-place it with priority.

*Done when:* Fixtures 13 to 16 style cases generated at scale validate.

### SF-405 Breakdown with known end versus open end (M)

Support breakdowns with no known end (estimate, then extend) and shortened outages (machine back early: pull work left).

*Done when:* Two-step scenarios (extend, then end early) validate at each step.

### SF-406 Stability objective (L)

Measure disruption (operations moved, minutes moved, machines changed) and add it to the repair objective so planners are not handed a different plant.

*Done when:* On medium, repaired schedules move at most a third of the operations that a full re-schedule would.

### SF-407 Multiple concurrent breakdowns (M)

Second breakdown arrives while the first is still active. Repair on top of a repaired schedule.

*Done when:* Chained scenarios (three breakdowns) validate against each predecessor.

### SF-408 Repair deadline (M)

Return the best valid repair found within a deadline; fall back to right-shift only if nothing better is ready.

*Done when:* A 1 s deadline on full still returns a valid repair.

### SF-409 Material-driven repair (M)

Late or short material arrival is a breakdown of a different kind. Reuse the repair engine for a delayed arrival.

*Done when:* Generated delayed-arrival scenarios validate (validator gains the arrival change as context).

### SF-410 Repair explanation (M)

For each moved operation, record why (machine down, predecessor moved, material taken).

*Done when:* UI can list moved operations with reasons; test checks reasons on small.

### SF-411 Rush order insertion (L)

Insert an urgent order into a running schedule using the repair engine, freezing started work.

*Done when:* Inserted order meets its due date when capacity allows; all else valid.

### SF-412 Breakdown inside a frozen window (M)

Combine the planner's frozen window (SF-318) with a breakdown: frozen work on the broken machine still has to move.

*Done when:* Rules written in SPEC; fixtures and generated cases validate.

### SF-413 Repair versus full reschedule report (M)

For every scenario compare repair KPIs and disruption against a full re-schedule.

*Done when:* Report on medium shows both for all 25 scenarios.

### SF-421 Repair performance (L)

Bring the median repair under 1.5 s and the worst under 5 s on the full profile (budgets B02, B03): no full-plant passes, warm timelines kept in memory between repairs.

*Done when:* B02 and B03 met on the target.

### SF-422 Repair benchmark harness (M)

Time every scenario, check validity, and print a distribution; run it as part of `bench`.

*Done when:* bench reports B02 and B03 from real runs.

### SF-423 Rollback (M)

Planners may reject a repair. Keep the previous schedule and allow reverting one or more repairs in order.

*Done when:* Repair then revert gives back the exact baseline digest.

## M5. History store

Fifty million movements on disk, ingested quickly, crash-safe, indexed for genealogy and stock queries.

### SF-501 Store layout and ingest (XL)

Design the on-disk format: an append-only movement log in posting order, segment files, and per-batch index blocks. Implement ingest of movements.tsv.gz into an empty store.

*Done when:* Ingest of the small profile completes and every row can be read back by sequence number.

### SF-502 Batch index (L)

Index movements by batch (including the parent of SPLIT and MERGE rows) so all movements of one batch come back in one or two reads.

*Done when:* Random batch lookups on medium under 1 ms p99 after warm-up.

### SF-503 Genealogy graph on disk (L)

Store parent and child edges (issue to order, order to produced batch, split, merge) in compressed adjacency lists, excluding reversed movements.

*Done when:* rawOf on small matches the reference for every unit.

### SF-504 Reversal handling (M)

A REVERSAL cancels another movement completely: in balances, in genealogy and in as-of answers. Handle reversals that arrive after the reversed row has been indexed.

*Done when:* All wrong-issue cases in the tiny history give reference answers.

### SF-505 Fast ingest (L)

Parallel parse and decompress, batched index writes, sorted runs merged in the background. Budget B07: 50M movements in 300 s.

*Done when:* B07 met on the target.

### SF-506 Late postings and out-of-order effective times (M)

Posting order and effective time disagree for about 2% of rows. Keep both orders queryable without re-sorting the log.

*Done when:* As-of answers for every late-posted batch match the reference.

### SF-507 Crash safety (L)

Ingest can be killed at any point. On restart the store must be at a clean prefix of the input (by sequence number) and resume from there.

*Done when:* Kill test: 50 random kill points during small ingest, every restart resumes and ends with exact answers.

### SF-508 Incremental ingest (M)

Append new movements to an existing store (the daily feed) without rebuilding indexes.

*Done when:* Ingesting the small file in ten chunks gives the same answers as one go.

### SF-509 Compaction (M)

Merge small segments and drop superseded index blocks without blocking queries.

*Done when:* Queries keep returning exact answers during compaction (concurrent test).

### SF-510 Fast reopen (M)

Open a fully ingested store and answer the first query within budget B13 (3 s) without scanning the log.

*Done when:* B13 met on the target.

### SF-511 Store integrity check (M)

A `shopfloor store-check` command that verifies checksums, index consistency and counts against the log.

*Done when:* Corrupting one byte in any file is detected and named.

### SF-512 Disk footprint (M)

Keep the full store under 6 GB on disk (raw TSV is about 2.5 GB uncompressed) with delta and varint encodings.

*Done when:* Footprint reported by bench; under 6 GB at full.

### SF-513 Concurrent readers during ingest (L)

Queries must see a consistent prefix while ingest runs.

*Done when:* A reader thread checking balances of finished trees never sees a partial tree.

### SF-514 Genealogy as of a date (L)

Trace using only movements effective before a date (what we knew then), needed for audits.

*Done when:* Generated answers for 500 dated traces match the reference.

## M6. Trace and balance queries

The answers a quality engineer and an auditor ask for. Every one is checked against answers.json exactly.

### SF-601 Backward trace (L)

rawOf(batch): every raw batch a unit came from, through splits, merges, remnant carry-over and orders, sorted, excluding reversed issues. Budget B08: p99 20 ms.

*Done when:* H1 passes in full at every profile; B08 met.

### SF-602 Forward trace (L)

unitsFrom(batch): how many finished units a batch ended up in (a recall query). Fan-out is large for raw batches used by 25 trees. Budget B09.

*Done when:* H2 passes; B09 met.

### SF-603 As-of on-hand (L)

onHandAsOf(batch, time) using effective time, not posting order, with reversals applied. Budget B10: p99 5 ms.

*Done when:* H3 passes; B10 met.

### SF-604 Balance report (L)

Final on-hand of every batch summarised as in answers.json (digest, total, non-zero count, per material). Budget B11.

*Done when:* H4 passes; B11 met.

### SF-605 Whole-population trace (XL)

Trace every one of about 20M finished units and produce the unit count, pair count and digest in answers.json (budget B12, 10 minutes). Needs shared work across units of the same tree rather than 20M independent walks.

*Done when:* H5 passes; B12 met.

### SF-606 Trace with quantities (M)

Return not just which raw batches but how much of each was consumed along the path, using proportional attribution through mixes. Define the rule in SPEC first.

*Done when:* Hand-worked example in the spec and a test on tiny.

### SF-607 Trace by order and by time window (M)

Which units contain material received between two dates; which orders consumed a batch.

*Done when:* Queries cross-checked against the reference replay on small.

### SF-608 Mass balance exceptions (M)

List batches whose movements do not balance or go negative in effective time. Generated data has none; inject faults in a test copy and find them all.

*Done when:* All injected faults found, no false positives on clean data.

### SF-609 As-of balance for a whole plant (L)

On-hand of every batch at a plant as of a date (month-end stock), with transfers changing location.

*Done when:* Generated answers for 12 month-ends match the reference.

### SF-610 Recall report (M)

Given a raw batch, list affected finished units with ship status and plant, ready to export.

*Done when:* Report on small matches unitsFrom counts and SHIP rows.

### SF-611 Where-used across plants (M)

Follow transferred batches across plants and report per plant.

*Done when:* Cross-plant cases on small match the reference.

### SF-612 Trace query language (L)

A small query language over the genealogy (paths, filters by material, plant, date) with a planner that uses the indexes.

*Done when:* 20 written queries return reference answers on small.

### SF-613 Trace cache (M)

Cache closures of intermediate batches shared by many units so repeated traces are cheap, with correct invalidation when late postings or reversals arrive.

*Done when:* Cached and uncached answers identical under concurrent ingest.

### SF-614 Trace export (M)

Export a trace as a document planners can attach to a quality report (JSON and CSV).

*Done when:* Export of a sampled unit lists exactly its raw batches.

## M7. HTTP API

The JSON API used by the screens. Bound to localhost, documented in SPEC section 9.

### SF-701 Schedule window API (L)

GET /api/schedule?plant&from&to returns bars for the visible window of the live schedule, with paging by machine rows. Must stay fast at full scale.

*Done when:* p95 under 100 ms for a 7-day window of 500 machines at full.

### SF-702 Breakdown replay API (L)

POST /api/breakdowns/{n}/replay runs the repair and returns the change set (moved operations, before and after) and the validator report.

*Done when:* Endpoint returns a valid repair for every scenario on small.

### SF-703 Batch trace API (M)

GET /api/trace/back/{batch} and /api/trace/forward/{batch} backed by the history store.

*Done when:* Answers match the store; 404 for unknown batches.

### SF-704 Validate API (M)

POST a schedule (or a change set) and get the validator report with explanations (SF-212).

*Done when:* Fixture schedules posted through the API give the fixture counts.

### SF-705 Run scheduler API (M)

Start a scheduling run, stream progress (SF-321) over server-sent events, fetch the result.

*Done when:* Browser receives progress events and the final KPIs.

### SF-706 Order and KPI APIs (M)

Order detail (routing, assignments, lateness reason), KPI dashboard per plant and week.

*Done when:* Numbers match the validator's KPIs.

### SF-707 API error format and limits (S)

One error envelope everywhere, request size limits, per-endpoint timeouts.

*Done when:* Tests for oversize body, bad parameters, timeouts.

### SF-708 Move API (M)

POST a drag-and-drop move; returns the snapped placement and incremental validation (SF-340, SF-341).

*Done when:* Round trip under 60 ms p95 at full.

### SF-709 Model edit API (M)

Cancel an order, change quantity, add downtime (SF-207) and trigger a repair.

*Done when:* Edits are reflected in the next schedule window.

### SF-710 Read-only and planner roles (M)

Two local roles: viewers cannot move work or run repairs.

*Done when:* API refuses writes for viewers; tests.

## M8. Planner screens

The web UI planners actually use. Plain TypeScript, no framework, served by the Java server.

### SF-801 Live schedule Gantt (M)

Switch the Gantt from planted demo data to /api/schedule, with plant and work centre filters.

*Done when:* Shows the full live schedule of any plant.

### SF-802 Gantt interactions (L)

Zoom, pan, hover details, select an order to highlight its whole routing across machines, show calendars and downtime as shaded bands.

*Done when:* Playwright test covers zoom, select and highlight.

### SF-803 Tiled renderer for 5,000 rows (XL)

Drawing every bar each frame does not scale. Render tiles of time by machine ranges offscreen, reuse them while scrolling, re-render only changed tiles. Budget B14.

*Done when:* B14 met in Chrome on the target.

### SF-804 Drag and drop (L)

Drag an operation to another time or machine; show the snapped slot and any violation live using the move API.

*Done when:* Playwright test performs a valid and an invalid move.

### SF-805 Breakdown replay screen (L)

Pick a scenario, run the repair, animate moved operations from old to new place, list them with reasons.

*Done when:* Screen shows every moved operation with its reason on small.

### SF-806 Batch trace screen (M)

Enter a unit or batch, draw the genealogy as a layered graph (raw batches, mixes, splits, orders, units), expand on click.

*Done when:* Trace of a sampled unit shows exactly its raw batches from answers.json.

### SF-807 KPI dashboard (M)

Weighted tardiness, late orders, setup minutes and utilisation per plant and week, with drill-down to orders.

*Done when:* Numbers match the API.

### SF-808 Order view (M)

Routing with assignments, lateness reason (SF-319), material status.

*Done when:* Shown for any order of the live schedule.

### SF-809 Keyboard navigation and accessibility pass (S)

Tab order, focus rings, labels, contrast.

*Done when:* Automated accessibility check reports no errors on all screens.

### SF-811 Material availability chart (M)

Cumulative arrivals against reservations per material over time.

*Done when:* Chart matches the scheduler's material timeline.

### SF-812 Schedule comparison view (L)

Two schedules side by side (before and after a repair, two scenarios) with moved bars linked.

*Done when:* Moved operations highlighted exactly as the diff reports.

### SF-810 UI performance harness (M)

Playwright script that records frame times while scrolling and zooming, used by bench for B14.

*Done when:* bench prints B14 from a real run.

## M9. Benchmarks and target runs

Turning the budgets into numbers measured on the 4-core target, and keeping them there.

### SF-901 Bench runs every budget (M)

Bench only measures B04 today. Wire every budget to its measurement as the parts land, with correctness checked in the same run.

*Done when:* bench prints a number for every budget.

### SF-902 Target machine script (M)

One script that generates the full profile, runs bars and bench with the right heap flags and writes a report with machine details.

*Done when:* A clean run on a fresh target produces the report.

### SF-903 Thread count control (S)

All parallel code must honour a single --threads option so runs on a larger developer machine can be made comparable with the 4-core target.

*Done when:* --threads 4 limits every pool.

### SF-904 Profiling notes (M)

Record allocation and CPU profiles for the scheduler, repair and ingest using the JDK's built-in flight recorder, and keep the findings in docs/PERF.md.

*Done when:* docs/PERF.md has a profile summary per budget.

### SF-905 Bench history (M)

Store bench results per commit and plot trends in the UI.

*Done when:* Trend view shows the last 20 runs.

### SF-906 Bars in CI (M)

Run tests, fixtures and bars on tiny and small for every change.

*Done when:* One make target used by CI; fails on any regression.

### SF-908 JVM settings study (M)

Compare garbage collectors and heap sizes for scheduler, repair and ingest on the target and document the chosen flags.

*Done when:* Chosen flags recorded in docs/PERF.md with numbers.

### SF-909 Scaling study (M)

Measure scheduler, repair and ingest at tiny, small, medium and full and fit how each grows, to catch accidental quadratic paths.

*Done when:* Plot and notes in docs/PERF.md; no step grows worse than n log n.

### SF-907 Medium profile soak (L)

Run schedule, 25 repairs and history queries on medium in a loop for an hour and check memory and answers stay stable.

*Done when:* No growth beyond 10% heap after warm-up; all answers exact.

## M10. Product features

What turns the engines into a planning product.

### SF-951 What-if scenarios (L)

Copy the plant model, apply edits (extra shift, new machine, rush order), schedule, and compare KPIs side by side with the live plan.

*Done when:* Three scenarios on small compare correctly.

### SF-952 Capacity planning view (L)

Weekly load versus capacity per work centre over the horizon, with overtime suggestions.

*Done when:* Matches SF-208 figures.

### SF-953 Shift and calendar editor (M)

Edit shift patterns and holidays per plant in the UI, re-validate affected work.

*Done when:* Edits round-trip to calendars.tsv.

### SF-954 Dispatch list per machine (M)

Printable list of the next shift's operations per machine in run order with setups.

*Done when:* List equals the schedule order.

### SF-955 Schedule versioning (L)

Every published schedule is kept with a version, author note and KPIs; compare two versions.

*Done when:* Diff of two versions lists moved operations exactly.

### SF-956 Import from files (M)

Import orders and routings from CSV in the documented layout, with row-level errors.

*Done when:* Generated model exported to CSV and re-imported gives the same digest.

### SF-957 Export (M)

Export schedules and trace reports to CSV.

*Done when:* Exports parse back identically.

### SF-958 Operator feedback loop (L)

Record actual start and end times of operations from the floor and re-time the rest of the plan.

*Done when:* Feeding the planted schedule's times back gives zero changes; delays trigger a repair.

### SF-959 Multi-plant material (M)

Some materials are shared between plants with transfer times; schedule respecting inter-plant supply.

*Done when:* Generator option and validator rule; fixtures.

### SF-960 Units and time zones (S)

Display minutes as plant-local dates and times; plants in different zones.

*Done when:* UI shows correct local times for a plant offset by 5:30.
