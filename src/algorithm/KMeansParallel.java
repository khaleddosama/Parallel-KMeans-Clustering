package algorithm;

import config.KMeansConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import java.util.concurrent.RecursiveTask;
import model.Cluster;
import model.Point;

public class KMeansParallel implements AutoCloseable {

    private final ForkJoinPool pool;
    private int lastIterations;

    public KMeansParallel(int parallelism) {
        this.pool = new ForkJoinPool(parallelism);
    }

    public KMeansParallel() {
        this(Runtime.getRuntime().availableProcessors());
    }
     public int getLastIterations() {
        return lastIterations;
    }

    public List<Cluster> fit(List<Point> points, KMeansConfig config) {
        if (points == null || points.isEmpty()) {
            throw new IllegalArgumentException("points cannot be an empty list or null");
        }

        if (config == null) {
            throw new IllegalArgumentException("Invalid config");
        }

        if (config.getK() > points.size()) {
            throw new IllegalArgumentException("Invalid k");
        }

        int n = points.size();
        int k = config.getK();
        int threshold = config.getParallelThreshold();

        double[] xs = new double[n];
        double[] ys = new double[n];

        for (int i = 0; i < n; i++) {
            Point p = points.get(i);

            if (p == null) {
                throw new IllegalArgumentException("points must not contain null elements");
            }

            xs[i] = p.getX();
            ys[i] = p.getY();
        }

        List<Cluster> initial = initializeClusters(points, config);

        double[] cx = new double[k];
        double[] cy = new double[k];

        for (int c = 0; c < k; c++) {
            Point centroid = initial.get(c).getCentroid();
            cx[c] = centroid.getX();
            cy[c] = centroid.getY();
        }

        int[] assignments = new int[n];
        double maxMovement = 0.0;
        int iterations = 0;

        for (int i = 0; i < config.getMaxIterations(); i++) {
            iterations++;

            pool.invoke(new KMeansAssignTask(xs, ys, cx, cy, assignments, 0, n, threshold));

            Partial p = pool.invoke(new UpdateTask(xs, ys, assignments, k, 0, n, threshold));

            maxMovement = 0.0;

            for (int c = 0; c < k; c++) {
                if (p.counts[c] == 0) {
                    continue;
                }

                double newX = p.sumX[c] / p.counts[c];
                double newY = p.sumY[c] / p.counts[c];

                maxMovement = Math.max(
                        maxMovement,
                        Math.hypot(newX - cx[c], newY - cy[c]));

                cx[c] = newX;
                cy[c] = newY;
            }

            if (maxMovement <= config.getTolerance()) {
                break;
            }
        }
        lastIterations = iterations;
        if (maxMovement != 0.0) {
            pool.invoke(new KMeansAssignTask(xs, ys, cx, cy, assignments, 0, n, threshold));
        }

        List<Cluster> result = new ArrayList<>(k);

        for (int c = 0; c < k; c++) {
            result.add(new Cluster(c, new Point(cx[c], cy[c])));
        }

        for (int i = 0; i < n; i++) {
            Point pt = points.get(i);
            pt.setClusterId(assignments[i]);
            result.get(assignments[i]).addPoint(pt);
        }

        return result;
    }
    
    public List<Cluster> fitWithRestarts(List<Point> points,
           KMeansConfig config, int restarts) {

        if (config == null) {
            throw new IllegalArgumentException("Invalid config");
        }

        if (restarts <= 0) {
            throw new IllegalArgumentException("Restarts must be positive");
        }

        List<Cluster> bestClusters = null;
        double bestSSE = Double.POSITIVE_INFINITY;

        for (int i = 0; i < restarts; i++) {

            KMeansConfig restartConfig = new KMeansConfig(config.getK(),config.getMaxIterations(),
                    config.getTolerance(),config.getParallelThreshold(),config.getRandomSeed() + i);

            List<Cluster> currentClusters = fit(points, restartConfig);

            double currentSSE = computeSSE(currentClusters, restartConfig);

            if (currentSSE < bestSSE) {
                bestSSE = currentSSE;
                bestClusters = currentClusters;
            }
        }

        if (bestClusters == null) {
            throw new IllegalStateException("No valid clustering result found");
        }
        for (int i = 0; i < bestClusters.size(); i++) {
        Cluster cluster = bestClusters.get(i);

        List<Point> clusterPoints = cluster.getPoints();

            for (int j = 0; j < clusterPoints.size(); j++) {
                Point point = clusterPoints.get(j);
                point.setClusterId(cluster.getId());
            }
        }

        return bestClusters;
    }


    public double computeSSE(List<Cluster> clusters, KMeansConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("Invalid config");
        }

        int threshold = config.getParallelThreshold();

        double sse = 0.0;

        for (int i = 0; i < clusters.size(); i++)  {
            Cluster cluster = clusters.get(i);
            List<Point> clusterPoints = cluster.getPoints();

            if (clusterPoints.isEmpty()) {
                continue;
            }

            sse += pool.invoke(new SSETask(clusterPoints,cluster.getCentroid(),0,
                    clusterPoints.size(),threshold));
        }

        return sse;
    }

    @Override
    public void close() {
        pool.shutdown();
    }

    private List<Cluster> initializeClusters(List<Point> points, KMeansConfig config) {

        List<Point> seeds = new ArrayList<>(points);
        Collections.shuffle(seeds, new Random(config.getRandomSeed()));

        List<Cluster> clusters = new ArrayList<>(config.getK());

        for (Point seed : seeds) {
            boolean found = false;

            for (Cluster cluster : clusters) {
                Point centroid = cluster.getCentroid();

                if (seed.getX() == centroid.getX()
                        && seed.getY() == centroid.getY()) {
                    found = true;
                    break;
                }
            }

            if (!found) {
                int id = clusters.size();

                clusters.add(new Cluster(id,
                        new Point(seed.getX(), seed.getY())));
            }

            if (clusters.size() == config.getK()) {
                break;
            }
        }

        if (clusters.size() < config.getK()) {
            throw new IllegalArgumentException("K cannot exceed the number of unique points");
        }

        return clusters;
    }

    static class KMeansAssignTask extends RecursiveAction {

        private final double[] xs, ys;
        private final double[] cx, cy;
        private final int[] assignments;
        private final int start, end, threshold;

        KMeansAssignTask(
                double[] xs, double[] ys,
                double[] cx, double[] cy,
                int[] assignments,
                int start, int end, int threshold) {

            this.xs = xs;
            this.ys = ys;
            this.cx = cx;
            this.cy = cy;
            this.assignments = assignments;
            this.start = start;
            this.end = end;
            this.threshold = threshold;
        }

        @Override
        protected void compute() {

            if (end - start <= threshold) {

                for (int i = start; i < end; i++) {
                    int best = 0;
                    double bestDist = Double.MAX_VALUE;

                    for (int c = 0; c < cx.length; c++) {
                        double dx = xs[i] - cx[c];
                        double dy = ys[i] - cy[c];
                        double d = dx * dx + dy * dy;

                        if (d < bestDist) {
                            bestDist = d;
                            best = c;
                        }
                    }

                    assignments[i] = best;
                }

                return;
            }

            int mid = (start + end) / 2;

            invokeAll(
                    new KMeansAssignTask(
                            xs, ys, cx, cy, assignments,
                            start, mid, threshold),

                    new KMeansAssignTask(
                            xs, ys, cx, cy, assignments,
                            mid, end, threshold));
        }
    }

    static class Partial {

        final double[] sumX, sumY;
        final int[] counts;

        Partial(int k) {
            sumX = new double[k];
            sumY = new double[k];
            counts = new int[k];
        }

        void merge(Partial o) {
            for (int c = 0; c < counts.length; c++) {
                counts[c] += o.counts[c];
                sumX[c] += o.sumX[c];
                sumY[c] += o.sumY[c];
            }
        }
    }

    static class UpdateTask extends RecursiveTask<Partial> {

        private final double[] xs, ys;
        private final int[] assignments;
        private final int k, start, end, threshold;

        UpdateTask(
                double[] xs, double[] ys,
                int[] assignments, int k,
                int start, int end, int threshold) {

            this.xs = xs;
            this.ys = ys;
            this.assignments = assignments;
            this.k = k;
            this.start = start;
            this.end = end;
            this.threshold = threshold;
        }

        @Override
        protected Partial compute() {

            if (end - start <= threshold) {

                Partial p = new Partial(k);

                for (int i = start; i < end; i++) {
                    int c = assignments[i];

                    p.counts[c]++;
                    p.sumX[c] += xs[i];
                    p.sumY[c] += ys[i];
                }

                return p;
            }

            int mid = (start + end)  / 2;

            UpdateTask left = new UpdateTask(xs, ys, assignments, k, start, mid, threshold);

            UpdateTask right = new UpdateTask(xs, ys, assignments, k, mid, end, threshold);

            left.fork();

            Partial r = right.compute();
            Partial l = left.join();

            l.merge(r);

            return l;
        }
    }

    static class SSETask extends RecursiveTask<Double> {

        private final List<Point> points;
        private final Point centroid;
        private final int start, end, threshold;

        SSETask(
                List<Point> points, Point centroid,
                int start, int end, int threshold) {

            this.points = points;
            this.centroid = centroid;
            this.start = start;
            this.end = end;
            this.threshold = threshold;
        }

        @Override
        protected Double compute() {

            if (end - start <= threshold) {

                double sse = 0.0;

                for (int i = start; i < end; i++) {
                    sse += points.get(i).squaredDistanceTo(centroid);
                }

                return sse;
            }

            int mid = (start + end) / 2;

            SSETask left = new SSETask(
                    points, centroid, start, mid, threshold);

            SSETask right = new SSETask(
                    points, centroid, mid, end, threshold);

            left.fork();

            double r = right.compute();

            return left.join() + r;
        }
    }
}
