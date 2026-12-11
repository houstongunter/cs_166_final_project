package aisc;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Supplier;

public final class HomeFrame extends JFrame {

    public HomeFrame() {
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(820, 540);
        setLocationRelativeTo(null);

        add(createHomePanel());
    }

    private JPanel createHomePanel() {
        JPanel panel = new JPanel(new BorderLayout(16, 16));
        panel.setBorder(BorderFactory.createEmptyBorder(36, 44, 36, 44));

        JLabel title = new JLabel("AISC Club Manager", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 28f));
        panel.add(title, BorderLayout.NORTH);

        JButton manageData = new JButton("Manage Data");
        manageData.setFont(manageData.getFont().deriveFont(Font.BOLD, 20f));
        manageData.addActionListener(event -> openScreen(DataManagementFrame::new));

        JButton runReports = new JButton("Run Reports");
        runReports.setFont(runReports.getFont().deriveFont(Font.BOLD, 20f));
        runReports.addActionListener(event -> openScreen(ReportManagementFrame::new));

        JPanel choices = new JPanel(new GridLayout(1, 2, 18, 18));
        choices.add(createChoicePanel(manageData));
        choices.add(createChoicePanel(runReports));

        JPanel center = new JPanel(new BorderLayout(12, 24));
        center.add(choices, BorderLayout.CENTER);
        panel.add(center, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createChoicePanel(JButton button) {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.add(button, BorderLayout.CENTER);
        return panel;
    }

    private void openScreen(Supplier<? extends JFrame> screenFactory) {
        JFrame screen = screenFactory.get();
        screen.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                setVisible(true);
                toFront();
                requestFocus();
            }
        });
        setVisible(false);
        screen.setVisible(true);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new HomeFrame().setVisible(true));
    }
}
