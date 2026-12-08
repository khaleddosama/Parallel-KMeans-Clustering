package gui;

import algorithm.KMeansParallel;
import algorithm.KMeansSequential;
import config.KMeansConfig;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import model.Cluster;
import model.Point;

@SuppressWarnings("serial")
public final class MainFrame extends JFrame {
    static final double DATA_RANGE = 1_000.0;
    private static final long DATASET_SEED = 123L;
    private final ControlPanel controls = new ControlPanel(e -> startRun(), e -> showPlots());
    private final ClusterPanel sequentialPlot = new ClusterPanel("Sequential");
    private final ClusterPanel parallelPlot = new ClusterPanel("Parallel");
    private final JPanel plots = new JPanel(new GridLayout(1, 0));
    private final JTextArea results = new JTextArea();

    public MainFrame() {
        super("Parallel K-Means Clustering");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        add(controls, BorderLayout.NORTH);
        add(plots, BorderLayout.CENTER);
        add(results, BorderLayout.SOUTH);
        results.setEditable(false);
        showPlots();
        pack();
        setLocationRelativeTo(null);
    }

    private void showPlots() {
        plots.removeAll();
        sequentialPlot.setData(null);
        parallelPlot.setData(null);
        if (controls.getSelectedMode() != ControlPanel.Mode.PARALLEL) {
            plots.add(sequentialPlot);
        }
        if (controls.getSelectedMode() != ControlPanel.Mode.SEQUENTIAL) {
            plots.add(parallelPlot);
        }
        plots.revalidate();
        plots.repaint();
        results.setText("");
    }

    private void startRun() {
        ControlPanel.Settings settings = controls.readSettings();
        if (settings != null) {
            showPlots();
            results.setText("Running...");
            controls.setRunning(true);
            new ClusteringWorker(settings).execute();
        }
    }

    private record Fit(double ms, double sse, ClusterPanel.PlotData plot) {}
    private record RunResult(Fit sequential, Fit parallel, int mismatches) {}

    private final class ClusteringWorker extends SwingWorker<RunResult, Void> {
        private final ControlPanel.Settings settings;

        ClusteringWorker(ControlPanel.Settings settings) {
            this.settings = settings;
        }

        @Override
        protected RunResult doInBackground() {
            KMeansConfig config = new KMeansConfig(settings.k(), 100, 1e-4, 2_000, 42L);
            List<Point> first = settings.mode() == ControlPanel.Mode.PARALLEL
                    ? List.of() : generatePoints(settings.count());
            List<Point> second = settings.mode() == ControlPanel.Mode.SEQUENTIAL
                    ? List.of() : generatePoints(settings.count());
            Fit sequential = null;
            Fit parallel = null;
            if (!first.isEmpty()) {
                KMeansSequential algorithm = new KMeansSequential();
                sequential = measure(first, () -> algorithm.fit(first, config));
            }
            if (!second.isEmpty()) {
                try (KMeansParallel algorithm = new KMeansParallel()) {
                    parallel = measure(second, () -> algorithm.fit(second, config));
                }
            }
            int mismatches = 0;
            for (int i = 0; i < Math.min(first.size(), second.size()); i++) {
                if (first.get(i).getClusterId() != second.get(i).getClusterId()) {
                    mismatches++;
                }
            }
            return new RunResult(sequential, parallel, mismatches);
        }

        @Override
        protected void done() {
            try {
                RunResult result = get();
                Fit sequential = result.sequential();
                Fit parallel = result.parallel();
                results.setText("");
                showFit("Sequential", sequentialPlot, sequential);
                showFit("Parallel", parallelPlot, parallel);
                if (sequential != null && parallel != null) {
                    String speedup = parallel.ms() > 0
                            ? String.format(Locale.ROOT, "%.3fx", sequential.ms() / parallel.ms()) : "n/a";
                    results.append("Speedup: " + speedup + "\nAssignment mismatches: " + result.mismatches());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                results.setText("Run interrupted.");
            } catch (ExecutionException e) {
                results.setText("Run failed: " + e.getCause());
            } finally {
                controls.setRunning(false);
            }
        }
    }

    private void showFit(String name, ClusterPanel plot, Fit fit) {
        if (fit != null) {
            plot.setData(fit.plot());
            results.append(String.format(Locale.ROOT, "%s time: %,.3f ms%n%s SSE: %,.2f%n",
                    name, fit.ms(), name, fit.sse()));
        }
    }

    private static Fit measure(List<Point> points, Supplier<List<Cluster>> fit) {
        long start = System.nanoTime();
        List<Cluster> clusters = fit.get();
        double ms = (System.nanoTime() - start) / 1_000_000.0;
        double sse = 0;
        for (Cluster cluster : clusters) {
            sse += cluster.computeSSE();
        }
        return new Fit(ms, sse, ClusterPanel.sample(points, clusters));
    }

    private static List<Point> generatePoints(int count) {
        Random random = new Random(DATASET_SEED);
        List<Point> points = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            points.add(new Point(random.nextDouble() * DATA_RANGE, random.nextDouble() * DATA_RANGE));
        }
        return points;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MainFrame().setVisible(true));
    }
}
