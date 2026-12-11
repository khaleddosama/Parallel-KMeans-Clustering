package experiments;

import algorithm.KMeansParallel;
import algorithm.KMeansSequential;
import config.KMeansConfig;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import model.Cluster;
import model.Point;

public class KMeansExperiment {
    private static final int[] POINT_COUNTS = {10_000, 100_000, 500_000, 1_000_000};
    private static final int[] K_VALUES = {3, 5, 10};
    private static final int RUNS = 3;

    public static void main(String[] args) {
        System.out.printf(Locale.ROOT,

                        "%10s %3s %16s %14s %9s %10s %10s %12s %12s %19s %19s %16s %12s%n",
                        "Points", "K", "Sequential (ms)", "Parallel (ms)", "Speedup",
                        "Seq Iters", "Par Iters", "Seq ms/iter", "Par ms/iter",
                        "Sequential SSE", "Parallel SSE", "Max Mismatches", "SSE Check");


        KMeansSequential sequential = new KMeansSequential();
        try (KMeansParallel parallel = new KMeansParallel()) {
            for (int count : POINT_COUNTS) {
                List<Point> points = generatePoints(count);
                for (int k : K_VALUES) {
                    runExperiment(points, k, sequential, parallel);
                }
            }
            runRestartExperiment(sequential, parallel);
        }
    }

    private static void runRestartExperiment(KMeansSequential sequential, KMeansParallel parallel) {
        List<Point> points = generatePoints(100_000);
        KMeansConfig config = new KMeansConfig(5, 100, 1e-4, 2_000, 42L);
        int restarts = 5;

        double sequentialSingle = totalSse(sequential.fit(copyPoints(points), config));
        double parallelSingle = totalSse(parallel.fit(copyPoints(points), config));
        List<Point> sequentialPoints = copyPoints(points);
        List<Point> parallelPoints = copyPoints(points);

        long start = System.nanoTime();
        List<Cluster> sequentialBest = sequential.fitWithRestarts(sequentialPoints, config, restarts);
        double sequentialMs = (System.nanoTime() - start) / 1_000_000.0;

        start = System.nanoTime();
        List<Cluster> parallelBest = parallel.fitWithRestarts(parallelPoints, config, restarts);
        double parallelMs = (System.nanoTime() - start) / 1_000_000.0;

        double sequentialSse = totalSse(sequentialBest);
        double parallelSse = totalSse(parallelBest);
        System.out.println("\nRandom restarts bonus (100,000 points, K=5, seeds 42-46)");
        System.out.printf("%-12s %18s %18s %16s %16s%n",
                "Algorithm", "Single-run SSE", "Best restart SSE", "Restart time (ms)", "SSE improvement");
        System.out.printf(Locale.ROOT, "%-12s %18.10e %18.10e %16.3f %15.4f%%%n",
                "Sequential", sequentialSingle, sequentialSse, sequentialMs,
                100.0 * (sequentialSingle - sequentialSse) / sequentialSingle);
        System.out.printf(Locale.ROOT, "%-12s %18.10e %18.10e %16.3f %15.4f%%%n",
                "Parallel", parallelSingle, parallelSse, parallelMs,
                100.0 * (parallelSingle - parallelSse) / parallelSingle);
        System.out.printf(Locale.ROOT, "Restart speedup (five vs five): %.3fx%n", sequentialMs / parallelMs);
    }

    private static void runExperiment(List<Point> points, int k,
            KMeansSequential sequential, KMeansParallel parallel) {
        KMeansConfig config = new KMeansConfig(k, 100, 1e-4, 2_000, 42L);
        sequential.fit(copyPoints(points), config);
        parallel.fit(copyPoints(points), config);

        long[] sequentialTimes = new long[RUNS];
        long[] parallelTimes = new long[RUNS];
        double[] sequentialSse = new double[RUNS];
        double[] parallelSse = new double[RUNS];
        int mismatches = 0;
        int maxMismatches = 0;
        int[] sequentialIterations = new int[RUNS];
        int[] parallelIterations = new int[RUNS];
        boolean sseDiffers = false;

        for (int run = 0; run < RUNS; run++) {
            List<Point> sequentialPoints = copyPoints(points);
            List<Point> parallelPoints = copyPoints(points);

            long start = System.nanoTime();
            List<Cluster> sequentialClusters = sequential.fit(sequentialPoints, config);
            sequentialTimes[run] = System.nanoTime() - start;
            sequentialIterations[run] = sequential.getLastIterations();

            start = System.nanoTime();
            List<Cluster> parallelClusters = parallel.fit(parallelPoints, config);
            parallelTimes[run] = System.nanoTime() - start;
            parallelIterations[run] = parallel.getLastIterations();

            sequentialSse[run] = totalSse(sequentialClusters);
            parallelSse[run] = totalSse(parallelClusters);
            
            double tolerance = 1e-9 + 1e-12 * Math.max(sequentialSse[run], parallelSse[run]);
            if (Math.abs(sequentialSse[run] - parallelSse[run]) > tolerance) {
                sseDiffers = true;
            }
           mismatches = 0;

            for (int i = 0; i < points.size(); i++) {
                if (sequentialPoints.get(i).getClusterId() != parallelPoints.get(i).getClusterId()) {
                    mismatches++;
                }
            }

            maxMismatches = Math.max(maxMismatches, mismatches);
        }

        Arrays.sort(sequentialTimes);
        Arrays.sort(parallelTimes);
        Arrays.sort(sequentialSse);
        Arrays.sort(parallelSse);
        Arrays.sort(sequentialIterations);
        Arrays.sort(parallelIterations);
        
        if (sequentialTimes[0] <= 0 || parallelTimes[0] <= 0) {
            throw new IllegalStateException("Expected positive fit times");
        }

        int middle = RUNS / 2;
        double sequentialMs = sequentialTimes[middle] / 1_000_000.0;
        double parallelMs = parallelTimes[middle] / 1_000_000.0;
        
        double sequentialMsPerIteration =
                sequentialMs / sequentialIterations[middle];
        double parallelMsPerIteration =
                parallelMs / parallelIterations[middle];

        System.out.printf(Locale.ROOT,
                "%,10d %3d %16.3f %14.3f %8.3fx %10d %10d %12.6f %12.6f %19.12e %19.12e %16d %12s%n",
                points.size(), k, sequentialMs, parallelMs, sequentialMs / parallelMs,
                sequentialIterations[middle], parallelIterations[middle],
                sequentialMsPerIteration, parallelMsPerIteration,
                sequentialSse[middle], parallelSse[middle], maxMismatches,
                sseDiffers ? "DIFF" : "OK");
        
    }

    private static List<Point> generatePoints(int count) {
        Random random = new Random(123L);
        List<Point> points = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            points.add(new Point(random.nextDouble() * 1_000.0, random.nextDouble() * 1_000.0));
        }
        return points;
    }

    private static List<Point> copyPoints(List<Point> points) {
        List<Point> copy = new ArrayList<>(points.size());
        for (Point point : points) {
            copy.add(new Point(point.getX(), point.getY()));
        }
        return copy;
    }

    private static double totalSse(List<Cluster> clusters) {
        double sse = 0.0;
        for (Cluster cluster : clusters) {
            sse += cluster.computeSSE();
        }
        if (!Double.isFinite(sse) || sse < 0.0) {
            throw new IllegalStateException("Invalid SSE: " + sse);
        }
        return sse;
    }
}
