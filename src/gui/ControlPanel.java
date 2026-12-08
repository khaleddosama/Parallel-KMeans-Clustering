package gui;

import java.awt.FlowLayout;
import java.awt.event.ActionListener;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;

@SuppressWarnings("serial")
public final class ControlPanel extends JPanel {
    enum Mode { SEQUENTIAL, PARALLEL, BOTH }
    record Settings(int count, int k, Mode mode) {}

    private final JTextField points = new JTextField("10000", 7);
    private final JTextField clusters = new JTextField("3", 3);
    private final JComboBox<String> mode = new JComboBox<>(new String[]{"Sequential", "Parallel", "Both"});
    private final JButton run = new JButton("Run");

    ControlPanel(ActionListener onRun, ActionListener onModeChange) {
        super(new FlowLayout(FlowLayout.LEFT));
        addInput("Number of points", points);
        addInput("Clusters (K)", clusters);
        addInput("Mode", mode);
        mode.setSelectedIndex(2);
        mode.addActionListener(onModeChange);
        run.addActionListener(onRun);
        add(run);
    }

    private void addInput(String text, JComponent input) {
        JLabel label = new JLabel(text);
        label.setLabelFor(input);
        add(label);
        add(input);
    }

    Mode getSelectedMode() {
        return Mode.values()[mode.getSelectedIndex()];
    }

    Settings readSettings() {
        try {
            int count = Integer.parseInt(points.getText().trim());
            int k = Integer.parseInt(clusters.getText().trim());
            if (count >= 1 && count <= 5_000_000 && k >= 1 && k <= 100 && k <= count) {
                return new Settings(count, k, getSelectedMode());
            }
        } catch (NumberFormatException ignored) {
        }
        JOptionPane.showMessageDialog(this,
                "Enter 1 to 5,000,000 points and 1 to 100 clusters. K cannot exceed the number of points.",
                "Invalid input", JOptionPane.WARNING_MESSAGE);
        return null;
    }

    void setRunning(boolean running) {
        points.setEnabled(!running);
        clusters.setEnabled(!running);
        mode.setEnabled(!running);
        run.setEnabled(!running);
    }
}
