package gui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import model.Cluster;
import model.Point;

@SuppressWarnings("serial")
public final class ClusterPanel extends JPanel {
    private static final int MAX_DISPLAY_POINTS = 10_000;
    private PlotData data;

    record PlotData(List<Point> points, List<Point> centroids) {}

    public ClusterPanel(String title) {
        setBorder(BorderFactory.createTitledBorder(title));
        setBackground(Color.WHITE);
        setPreferredSize(new Dimension(360, 360));
    }

    void setData(PlotData data) {
        this.data = data;
        repaint();
    }

    static PlotData sample(List<Point> points, List<Cluster> clusters) {
        int size = Math.min(MAX_DISPLAY_POINTS, points.size());
        List<Point> sample = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            sample.add(points.get((int) ((long) i * points.size() / size)));
        }
        return new PlotData(sample, clusters.stream().map(Cluster::getCentroid).toList());
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int size = Math.min(getWidth() - 36, getHeight() - 52);
        if (size <= 0) {
            return;
        }
        int left = (getWidth() - size) / 2;
        int bottom = (getHeight() + size) / 2 + 6;
        double scale = size / MainFrame.DATA_RANGE;

        g.setColor(Color.LIGHT_GRAY);
        g.drawRect(left, bottom - size, size, size);
        if (data == null) {
            return;
        }

        for (Point point : data.points()) {
            int x = left + (int) Math.round(point.getX() * scale);
            int y = bottom - (int) Math.round(point.getY() * scale);
            g.setColor(clusterColor(point.getClusterId()));
            g.fillOval(x - 2, y - 2, 4, 4);
        }

        g.setColor(Color.BLACK);
        for (Point centroid : data.centroids()) {
            int x = left + (int) Math.round(centroid.getX() * scale);
            int y = bottom - (int) Math.round(centroid.getY() * scale);
            g.fillRect(x - 4, y - 4, 9, 9);
        }
    }

    private static Color clusterColor(int id) {
        return Color.getHSBColor((id * 0.618034f) % 1.0f, 0.75f, 0.8f);
    }
}
