# Parallel K-Means Clustering — Project Plan & Implementation Guide

> **Purpose:** A shared technical handoff for team members and AI coding agents. Read this document before implementing the next feature.
>
> **Current focus:** Implement and verify the **Experiment / Benchmarking** module now that the domain models, configuration, and both K-Means implementations have been developed.
>
> **Environment:** Java 25 · Apache NetBeans 31 · Apache Ant · Windows · Java Fork/Join · Java Swing (planned GUI)

---

## 1. Project Overview

This university project implements **K-Means Clustering** for two-dimensional points in two ways:

1. **Sequential K-Means:** Assigns every point to its closest centroid in a conventional, single-threaded loop.
2. **Parallel K-Means:** Uses Java's **Fork/Join Framework** to divide the assignment workload into independent tasks.

Both implementations should produce equivalent clustering results under the same data, initialization, parameters, and stopping conditions. We will compare their **runtime**, **speedup**, and **clustering quality (SSE)**, then present the results through a **Java Swing GUI** and the final report/presentation.

### Core K-Means flow

1. Validate dataset and configuration.
2. Choose `K` initial centroids from the input points.
3. Assign each point to its nearest centroid using **squared Euclidean distance**.
4. Recompute each centroid as the mean of the points assigned to it.
5. Repeat until the maximum centroid movement is below `tolerance` or `maxIterations` is reached.
6. Return clusters with consistent point memberships and calculate SSE.

**SSE:** `sum over clusters of sum over assigned points of squaredDistance(point, centroid)`.

**Speedup:** `sequentialRuntime / parallelRuntime`; above `1.0` indicates that the parallel implementation was faster in that measurement.

---

## 2. Current Progress & Confidence Level

| Area | Status | Details |
|---|---|---|
| NetBeans Ant project setup | **Completed / previously verified** | `src` source root; JDK 25; `build.xml`, `nbproject/`, `manifest.mf`. |
| `model/Point.java` | **Completed / previously verified** | 2D coordinates, mutable cluster assignment, distance methods. |
| `model/Cluster.java` | **Completed / previously verified** | Point membership, centroid mean/recalculation, SSE, empty-cluster handling. |
| `config/KMeansConfig.java` | **Completed / previously verified** | `k`, `maxIterations`, `tolerance`, `parallelThreshold`, `randomSeed`. |
| `algorithm/KMeansSequential.java` | **Completed / previously verified** | Seeded initialization, assignment, centroid update, convergence, final membership refresh. |
| `algorithm/KMeansParallel.java` | **Reported implemented by the team** | **Inspect source and confirm correctness/equivalence before benchmarking.** No final code or test output for this class was supplied in this conversation. |
| `experiment/KMeansExperiment.java` | **Next to implement** | Dataset generation, controlled benchmarks, runtime/SSE/speedup reporting. |
| `gui/` + application entry point | **Planned** | Swing controls, 2D visualization, results display. |
| Final tests, report, presentation | **Planned** | Integration/benchmark validation, 3–5 page report, 5–8 minute team presentation. |

**Important:** This is a handoff plan, **not a claim that every source file was inspected directly**. Verify the checked-out repository state before coding. A past README describes the final intended functionality and does not prove that a component is implemented.

---

## 3. Repository Architecture

The project uses **NetBeans Java with Ant**, so physical Java packages live directly under `src/` (NetBeans displays them as *Source Packages*).

```text
Parallel-KMeans-Clustering/
├── src/
│   ├── model/
│   │   ├── Point.java                    [implemented]
│   │   └── Cluster.java                  [implemented]
│   ├── config/
│   │   └── KMeansConfig.java             [implemented]
│   ├── algorithm/
│   │   ├── KMeansSequential.java         [implemented]
│   │   └── KMeansParallel.java           [reported implemented; verify]
│   ├── experiment/
│   │   └── KMeansExperiment.java         [NEXT]
│   ├── gui/
│   │   ├── MainFrame.java                [planned]
│   │   ├── ControlPanel.java             [planned]
│   │   └── ClusterPanel.java             [planned]
│   └── Main.java                         [planned GUI entry point]
├── nbproject/                             [shared NetBeans config]
├── build.xml                              [Ant build]
├── manifest.mf
├── .gitignore
├── README.md
├── build/                                 [generated; ignored]
└── dist/                                  [generated; ignored]
```

**Architecture rules**

- `model` contains data objects and geometry/cluster operations; it must not depend on GUI or experiments.
- `config` contains validated immutable algorithm parameters.
- `algorithm` runs clustering; it must not handle charts, printing, CSV results, or GUI interactions.
- `experiment` **orchestrates** both existing algorithms and reports measurements. It must not reimplement K-Means.
- `gui` handles user interaction and plotting, consuming existing algorithms and experiment results.
- `build/`, `dist/`, `nbproject/private/`, and `*.class` must remain ignored. Do not ignore the shared `nbproject/` folder.
- No `results/` folder is required; the team previously decided to omit it from the architecture. Console output is sufficient for the first experiment implementation.
- Empty directories are not tracked by Git until they contain a tracked file.

### Existing API contracts to check

These signatures/behaviors are based on the previously reviewed sequential code and Phase 1 model summaries. **Inspect the real files before using them.**

```java
// algorithm.KMeansSequential
public List<Cluster> fit(List<Point> points, KMeansConfig config);

// model.Point
public double squaredDistanceTo(Point other);
public double distanceTo(Point other);
public int getClusterId();

// model.Cluster
public Point getCentroid();
public double computeSSE();

// config.KMeansConfig
// constructor previously planned as (k, maxIterations, tolerance, parallelThreshold, randomSeed)
```

The exact `KMeansParallel.fit(...)` signature must be confirmed in source. If it differs, adapt the experiment call site without changing algorithm behavior.

### Sequential behavior that the parallel version must match

The reviewed `KMeansSequential.fit()` performs validation, seeded centroid selection, assignment, centroid mean updates, and a strict convergence check (`maxMovement < tolerance`). After stopping, if the last update moved centroids, it performs a **final assignment-only pass** so point memberships match the final centroid positions. **This final pass can leave a centroid no longer equal to the mean of its newly assigned points**; maintain the same termination semantics in both implementations for a fair comparison. Do not silently insert extra centroid-update iterations in only one version.

---

## 4. Implementation Phases

### Phase 1A — Project Setup, Models & Configuration — DONE

**Delivered:** NetBeans/Ant project, `Point`, `Cluster`, `KMeansConfig`, `.gitignore`.

**Previously checked:** JDK 25 compilation; package layout; distance and centroid logic; configuration validation; ignored generated files.

### Phase 1B — Sequential K-Means — DONE

**Delivered:** `algorithm/KMeansSequential.java` with seeded distinct initial point indices, nearest-centroid assignment, updates, stopping conditions, and final assignment synchronization.

**Previously checked:** Basic synthetic-data tests for initial centroids, membership, SSE, reproducibility, convergence, iteration bounds, empty clusters, invalid input; Ant compilation succeeded.

### Phase 2 — Parallel K-Means (Fork/Join) — REPORTED DONE; VERIFY

**Intended design:**

- `ForkJoinPool` executes a `RecursiveAction` such as `KMeansAssignTask`.
- Split ranges `[start, end)` recursively until their size is at or below `parallelThreshold`.
- Each task reads shared centroid coordinates and writes assignments only for its own disjoint point subset.
- Avoid concurrent writes to a shared mutable `Cluster` point list; aggregate memberships after parallel tasks finish, then update centroids.
- Match the sequential version's centroid initialization, tie-breaking, convergence semantics, and final assignment behavior.

**Before Phase 3:** Confirm the class exists, compiles, terminates, handles invalid inputs, and yields matching assignments/centroids/SSE on identical seeded datasets (allowing very small floating-point differences). Confirm no races or concurrent mutation of shared cluster lists.

### Phase 3 — Experiment / Benchmarking — **CURRENT NEXT TASK**

**Primary deliverable:** `src/experiment/KMeansExperiment.java`, which runs a reproducible comparison of the existing sequential and parallel implementations. Detailed plan follows.

### Phase 4 — Java Swing GUI — PLANNED

Implement the presentation layer *after* both algorithms and the experiment runner are verified:

- `MainFrame.java`: main window, panel composition, displays run status and results.
- `ControlPanel.java`: dataset size, `K`, selected execution mode, configuration inputs, Run control.
- `ClusterPanel.java`: plots 2D points by cluster color and centroids using clear markers.
- `Main.java`: launches the GUI on the Swing Event Dispatch Thread and configures the entry point.
- Use `SwingWorker` or an equivalent background execution mechanism for expensive clustering so the interface stays responsive.
- For very large datasets, draw a *sample* of points while calculating on the full dataset.
- Optional bonus: centroid movement animation and/or K-Means++ / multiple restarts, only after required behavior is complete.

### Phase 5 — Validation & Delivery — PLANNED

- Unit-style checks of distances, means, input validation and SSE; integration tests of both algorithms.
- Repeatable, honest benchmarking and performance charts based on measured—not fabricated—data.
- Inspect behavior on small datasets, large datasets and edge cases.
- Final report (**approximately 3–5 pages**) explaining K-Means, OOP design, Fork/Join strategy, runtime/SSE results, speedup and trade-offs.
- Short team presentation (**5–8 minutes**) covering algorithm, architecture, parallelism, experiment results and lessons learned.
- Update README to accurately describe the verified features and how the finished application runs.

---

## 5. Phase 3: Detailed Experiment Implementation Plan

### 5.1 Responsibility and boundaries

**File:** `src/experiment/KMeansExperiment.java`  
**Package:** `experiment`  
**Purpose:** Create inputs, call algorithms, measure runtimes, compute quality metrics, and print useful comparisons. **Do not** implement any centroid logic or parallel worker logic inside this class.

For the first version, keep this module minimal and console-based. Do not introduce GUI, third-party plotting libraries, CSV ingestion, output folders, Maven/Gradle migration, or external dependencies merely for benchmarking.

### 5.2 Inputs / settings

Use a sensible default experiment matrix (adjustable in code):

| Dataset points (N) | Values of K |
|---:|:---|
| 10,000 | 3, 5, 10 |
| 100,000 | 3, 5, 10 |
| 500,000 | 3, 5, 10 |
| 1,000,000 | 3, 5, 10 |

This yields **12 experiment configurations**, each comparing both implementations.

Suggested initial settings (not compulsory):

- `maxIterations = 100`
- `tolerance = 1e-4`
- `parallelThreshold = 2000` (tune only in dedicated experiments)
- `randomSeed = 42L` for initial centroid selection
- A **separate fixed dataset seed** for generating input points
- A small number of **warm-up runs** and **repeated timed runs**, keeping the first implementation manageable

Start with small data during development so failures are quick to diagnose; run the full matrix only after correctness checks pass.

### 5.3 Dataset generation

Implement a helper such as:

```java
private static List<Point> generateRandomPoints(int count, long seed)
```

- Generate `count` finite 2D `Point` objects using a deterministic `Random(seed)`.
- Example coordinate range: `0.0` to `1000.0` for both axes.
- **Important:** Because `Point.clusterId` is mutable, the sequential and parallel algorithms must receive **separate Point objects** with identical coordinates. Do not pass the same `List<Point>` objects to both in succession.
- The dataset generator and copying process must run **outside timed sections**.
- For repeated trials, create fresh equivalent input objects for each algorithm/trial to avoid stale cluster IDs or state leaking from earlier runs.
- Use the same initialization random seed for both algorithms.

### 5.4 Trial execution

For each `(N, K)` configuration:

1. Generate the base coordinate dataset with a known seed.
2. Construct one valid `KMeansConfig` for both algorithms.
3. Prepare **independent identical** copies of point objects for Sequential and Parallel.
4. Warm up the JVM with representative runs **not included in the measured result**.
5. Time **only** the clustering call (`fit`) with `System.nanoTime()`; do not include dataset generation, input copying, SSE computation, or console printing.
6. Compute total SSE separately from the final clusters:

   ```java
   double sse = 0.0;
   for (Cluster cluster : clusters) {
       sse += cluster.computeSSE();
   }
   ```

7. Verify every point belongs to exactly one valid cluster, the membership count sums to `N`, and results are consistent with final assigned cluster IDs.
8. Compare centroids/cluster memberships and SSE between implementations under consistent tie-breaking; use a reasonable **absolute + relative tolerance** for floating-point comparisons rather than strict `double ==`.
9. Repeat timed runs. Report a **median** (or clearly named mean) per algorithm instead of relying on one timing sample.
10. Calculate `speedup = sequentialMs / parallelMs` using positive measured times.
11. Print results in a stable, human-readable table.

**Fairness rules:** Keep dataset, `K`, stopping parameters, initialization seed, JVM, and machine consistent. Alternate trial order (or explicitly note a fixed order) to reduce warm-up and thermal bias. Avoid other heavy workloads while measuring. If feasible, record Java version and `Runtime.getRuntime().availableProcessors()`.

### 5.5 Suggested internal methods

These are **suggestions**, not mandatory exact APIs:

```java
public static void main(String[] args);              // Run experiment matrix
private static List<Point> generateRandomPoints(int count, long seed);
private static List<Point> copyPoints(List<Point> source);
private static double computeTotalSSE(List<Cluster> clusters);
private static void runExperiment(int pointCount, int k, ...);
private static void printResults(...);                // Output one result row
```

Keep the source readable. If a method becomes difficult to understand, extract a small helper. Avoid premature class hierarchies or complex benchmark infrastructure.

### 5.6 Output specification

At minimum print:

| Points | K | Sequential (ms) | Parallel (ms) | Speedup | Sequential SSE | Parallel SSE |
|---:|---:|---:|---:|---:|---:|---:|
| … | … | … | … | … | … | … |

**Do not insert hypothetical performance numbers into real output or reports.** Optionally add iteration counts if the algorithm provides them without invasive changes. A short metadata header (JDK, processors, tolerance, threshold, number of runs) will make the comparison easier to reproduce.

### 5.7 Required checks and edge cases

- **Compile:** NetBeans Ant `compile` succeeds with the current JDK.
- **Correctness:** On a small deterministic dataset, both versions produce compatible clusters, memberships, centroids and SSE.
- **Reproducibility:** Repeating the same configuration with the same seeds produces the same clustering outputs (timing can differ).
- **Validity:** Total assigned points equals `N`; cluster IDs are in `[0, K)`; SSE is finite and non-negative.
- **Special cases:** `K = 1`, `K = N` for a small dataset, repeated coordinates, clusters receiving no points, tolerance and maximum-iteration stopping behavior.
- **Performance:** Measured durations are positive, speedup is computed correctly, small datasets may show slowdowns, and no guaranteed speedup is claimed.
- **Memory:** Million-point runs may be expensive when copying data repeatedly. Perform trials sequentially and release unnecessary references; reduce experiment sizes for development if memory is constrained, but report what was actually run.

### 5.8 Definition of Done for Phase 3

Phase 3 can be marked complete when:

- [ ] The experiment runner compiles and executes on NetBeans/Ant.
- [ ] It tests several dataset sizes and K values, with no duplicated algorithm implementation.
- [ ] Sequential and parallel runs use separate but identical point datasets.
- [ ] Timing excludes generation, copying, SSE and printing.
- [ ] JVM warm-up and repeated measurements are accounted for.
- [ ] Runtime, speedup and SSE are reported and labeled clearly.
- [ ] Correctness checks detect any clustering mismatch rather than hiding it.
- [ ] The full matrix produces a real results table (or any environment limitation is explicitly documented).
- [ ] Only authorized scope/files were changed.
- [ ] A concise execution/test summary is prepared for the team.

---

## 6. Team Workflow and Git Practices

1. Assign one owner/reviewer to each feature: algorithms, experiments, GUI, and documentation/tests.
2. Before changing code, read existing APIs and check the current branch and working tree.
3. Prefer small, scoped commits that leave the project compiling.
4. Verify existing algorithms before using their outputs as a performance baseline.
5. Review changes (`git status`, `git diff`) before staging. Do not commit `build/`, `dist/`, `.class`, or `nbproject/private/` files.
6. Suggested commit messages:
   - `feat: implement parallel K-Means with ForkJoin`
   - `feat: add K-Means performance experiments`
   - `feat: add Swing clustering visualization`
   - `docs: finalize project report and presentation`
7. Do not allow an AI agent to commit, push, or rewrite unrelated files unless explicitly requested by the team.

---

## 7. Instructions for an AI Coding Agent — Next Task

**Context:** We have a NetBeans 31 / Ant / JDK 25 Java project with `model.Point`, `model.Cluster`, `config.KMeansConfig`, and sequential and parallel K-Means algorithm implementations. The next module to implement is `src/experiment/KMeansExperiment.java`.

**Agent instructions:**

1. Inspect existing repository files before writing anything, especially both `fit()` methods, `Cluster.computeSSE()`, config constructor, `.gitignore`, and Ant setup.
2. Confirm the parallel algorithm exists and compiles. If it is missing or incompatible, **report the blocker**; do not implement or rewrite the algorithm as part of the experiment task.
3. Implement **only** the experiment orchestration and minimal helper methods required for fair, reproducible performance comparison; follow Section 5.
4. Keep the original `model`, `config`, and `algorithm` code unchanged unless the team explicitly approves an out-of-scope fix.
5. Use equivalent *independent* point objects for Sequential and Parallel; seeded initialization must match.
6. Test with small data first; execute the full matrix when resource limits permit.
7. Compile with the existing Ant project; run experiments and verify SSE/correctness.
8. Do **not** add a GUI, `results/` directory, new libraries, or unrelated features. Do **not** rewrite README, change project configuration, or perform `git add/commit/push`.
9. Return a brief bullet-point summary stating files changed, settings used, tests run, actual outputs, known limitations and next steps. Do not claim any test passed unless executed.

### Questions to resolve from the actual repository (do not guess)

- Exact signature and constructor expectations of `KMeansParallel`.
- Whether the parallel class mirrors sequential tie-breaking and final assignment pass.
- Whether an application entry point already exists and how the experiment should be launched from NetBeans without changing global project settings.
- Whether any ongoing uncommitted changes belong to other teammates.

---

## 8. Final Deliverable Checklist

- [x] Core domain models and configuration (reported verified)
- [x] Sequential K-Means (reported verified)
- [ ] Parallel K-Means equivalence audit (implementation reported complete; verify)
- [ ] Experiment runner, measured results and correctness validation
- [ ] Java Swing GUI with responsive background execution
- [ ] Integration and performance testing
- [ ] Report (3–5 pages)
- [ ] Team presentation (5–8 minutes)
- [ ] Final README and clean Git repository

**Next action:** Inspect `src/algorithm/KMeansParallel.java` and existing APIs, then implement `src/experiment/KMeansExperiment.java` according to Section 5.
