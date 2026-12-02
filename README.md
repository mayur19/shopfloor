# Shopfloor

Shopfloor is an open-source production scheduler and material history for manufacturers running several plants. It plans 2 million operations across 5,000 machines in 40 plants, and it handles:
- routings, with sequence-dependent setups;
- shift calendars and planned downtime;
- material arrivals.

When a machine breaks down, Shopfloor repairs the plan in under five seconds. Its history of 50 million material movements lets anyone trace a finished unit back to the raw batches it came from.

This is an early-stage project. The data generators, the schedule validator and the checks are done. The scheduler, the repair engine and the history store, which are the interesting parts, are not. See [Where things stand](#where-things-stand).

## Why it is hard

Scheduling one plant well is hard enough: setups depend on what ran before, shifts have gaps, some steps cannot pause, and a material that arrives exactly to demand leaves no slack. Shopfloor has to do it for 40 plants at once on a 4-core machine. It then has to repair the plan after a breakdown without moving work that has already started, all inside five seconds. The history side has its own traps:
- late postings, where posting order and effective time disagree;
- reversed mis-issues, which must not show up in any trace;
- leftovers carried from one lot into the next, so genealogy crosses lot boundaries;
- raw batches shared by dozens of lots.

None of it can be eyeballed. Everything is checked by machine against generated data whose answers are known.

## The bars

Nothing counts as done until it passes these on generated data. They are defined in [docs/SPEC.md](docs/SPEC.md) section 8, and `make bars` runs them all.

- **No double-booked machine, ever.** Every schedule goes through the validator, which enforces eleven rules:
  - machine eligibility, setup time and processing time by working minutes;
  - unbroken runs for steps that cannot pause;
  - no double booking;
  - precedence with transfer lags, and release dates;
  - cumulative material availability;
  - calendar end.

  The validator is checked against 20 hand-worked fixtures, with the arithmetic in each file, and against planted schedules of up to 2M operations.
- **Planted instances.** Each machine is packed with work first, and the packed pieces are then chained into orders, so a feasible schedule and its makespan are known in advance. The scheduler must come within 3% of that makespan on all 20 instances, the largest of which is the full 2M operations.
- **Breakdown repair under five seconds at full load.** For each of 50 breakdown scenarios, the repaired plan must be valid, keep every started operation exactly where it was, and arrive in under 5 s on four cores.
- **Exact batch balance and traceability.** The generated history comes with an answer file containing:
  - the raw-batch set of 10,000 sampled units;
  - unit counts for sampled raw batches;
  - 3,752 as-of stock probes;
  - a digest of every batch's final balance;
  - a digest of every (unit, raw batch) pair across all 20.7 million finished units.

  The history store has to reproduce every one of them exactly. The answer file is checked by a slow, plain reference replay; that check has been run on the full 50,095,265 rows and agrees.
- **Time budgets.** 14 numeric budgets in [bench/budgets.json](bench/budgets.json), for example 180 s for the full initial schedule, 5 s for the worst repair, 300 s to ingest 50M movements, and 20 ms p99 for a backward trace. A budget is met only when measured on the full profile, on the target machine, with correct output.

## Stack

| Part | Choice |
|---|---|
| Engine, validator, generators, history store | Java 21, JDK only, no third-party libraries |
| HTTP API | the JDK's built-in `com.sun.net.httpserver`, bound to 127.0.0.1 |
| Planner screens | plain TypeScript compiled with `tsc` (the only dev dependency), canvas Gantt |
| Build | `make` with `javac --release 21`, or Maven (`pom.xml`, no dependencies) |
| Tests | a small runner in `src/test/java/shopfloor/testing`, so tests run offline |
| UI checks (planned) | Playwright driving Chrome |
| Target | Linux, 4 cores, 16 GB, no GPU, no network |

## Where things stand

| Area | Done | Pending |
|---|---|---|
| Plant generator | 40 plants, 5,000 machines, 2M operations at full scale, exact counts, four shift patterns, holidays, downtime, asymmetric setup matrices with triangle violations, eligibility subsets, tight materials, breakdown scenarios; pinned digests | multi-material steps, alternative routings, tools, batching ovens, maximum lags (M1) |
| Planted instances | 20 per profile, the largest at 2M operations, all validated | known-optimum small instances (SF-109) |
| History generator | 50,095,265 movements, 25.2M batches, 20.7M units, with reversals, late postings, remnant merges, transfers, scraps and adjustments; answers verified by the reference replay at every profile | rework loops, backdated corrections, partitioned files (M1) |
| Validator | all eleven rules plus the breakdown rules; 20/20 hand-worked fixtures; about 0.3 to 0.6 s for a 2M-operation schedule on a 10-core developer machine | incremental validation for drag and drop, explanations (SF-340, SF-212) |
| Plant model | TSV loading with integrity checks | binary snapshot for the 400 ms start budget (now about 1,300 ms), columnar storage (M2) |
| Scheduler | stub (`SF-301`) | everything in M3 |
| Breakdown repair | stub (`SF-401`) | everything in M4 |
| History store | stub (`SF-501`) | layout, ingest, crash safety, indexes (M5) |
| Trace and balance queries | stubs (`SF-601` to `SF-605`) | M6 |
| HTTP API | summary, machines, breakdowns, planted-schedule windows | schedule, repair, trace, validate, moves (M7) |
| Planner screens | Gantt of planted schedules, screen shells for repair and trace | live Gantt, tiled renderer for 5,000 rows, drag and drop, trace graph (M8) |
| Benchmarks | harness, 14 budgets, B04 measured | every other budget (M9) |

### Numbers today

`make bars PROFILE=full`:

| Bar | Result |
|---|---|
| V0 validator fixtures | 20/20 |
| S1 full schedule, zero violations | 0/1, blocked by SF-301 |
| P1 planted instances within 3% | 0/20, blocked by SF-301 |
| R1 breakdown repairs, valid and under 5 s | 0/50, blocked by SF-301 |
| H1 backward trace | 0/10,156, blocked by SF-501 |
| H2 forward trace | 0/782, blocked by SF-501 |
| H3 as-of on-hand | 0/3,752, blocked by SF-501 |
| H4 batch balance | 0/1, blocked by SF-501 |
| H5 every unit traced | 0/1, blocked by SF-501 |

`make bench PROFILE=full`: **0 of 14 budgets met.** B04 (model load) measured 1,300 ms against 400 ms. The other 13 are blocked by unbuilt parts.

The remaining work is in [docs/TASKS.md](docs/TASKS.md): 155 tasks across ten milestones (8 S, 86 M, 53 L, 8 XL).

## Getting started

You need JDK 21 or newer, `make`, and Node 22 for the screens.

```sh
make test                         # unit tests and fixtures
make gen PROFILE=tiny             # about 2,000 operations and 20,000 movements, a second or two
make verify-history PROFILE=tiny  # checks answers.json with the reference replay
make bars PROFILE=tiny
make bench PROFILE=tiny           # numbers print, marked NOT ELIGIBLE
cd web && npm install && cd ..
make serve PROFILE=tiny           # http://127.0.0.1:8080/
```

The profiles are `tiny`, `small`, `medium` and `full`. Generating `full` writes about 1 GB: around 2 minutes for the history, with an 8 GB heap. The reference replay at full needs about 20 GB of heap; `small` and `medium` are the practical sizes to check on a laptop.

## Layout

```
src/main/java/shopfloor/
  model/      plant model, calendars, availability arithmetic
  gen/        plant generator, planted instances, file IO
  schedule/   validator, fixtures, scheduler and repair stubs
  history/    movement generator, answer file, reference replay, store stub, trace checker
  bench/      bars and budgets
  api/        HTTP server
  cli/        command line
tests/fixtures/validator/   hand-worked validator cases
bench/budgets.json          time budgets
docs/                       SPEC, DATA, TASKS
web/                        planner screens (TypeScript)
```

## Contributing

Pick a task from [docs/TASKS.md](docs/TASKS.md). Every stub names its task id, and a test fails if code mentions an id that the task list does not define. Never change a pinned digest or an expected fixture value just to make a test pass: if the generator really has to change, re-pin the value in its own commit and explain why in the message.

## License

MIT, see [LICENSE](LICENSE).
