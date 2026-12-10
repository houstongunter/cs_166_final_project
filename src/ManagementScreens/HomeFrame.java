package aisc;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Supplier;

/** The GUI home screen for navigating to data-management pages and reports. */
public final class HomeFrame extends JFrame {

    private static final String HOME = "home";
    private static final String DATA = "data";

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel(cardLayout);

    public HomeFrame() {
        super("AISC Club Manager");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(700, 480));
        setSize(820, 540);
        setLocationRelativeTo(null);

        cards.add(createHomePanel(), HOME);
        cards.add(createDataPanel(), DATA);
        add(cards);
        cardLayout.show(cards, HOME);
    }

    private JPanel createHomePanel() {
        JPanel panel = new JPanel(new BorderLayout(16, 16));
        panel.setBorder(BorderFactory.createEmptyBorder(36, 44, 36, 44));

        JLabel title = new JLabel("AISC Club Manager", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 28f));
        panel.add(title, BorderLayout.NORTH);

        JLabel introduction = new JLabel(
                "<html><center>Choose what you want to do.<br>"
              + "Manage club records or run one of the seven reports.</center></html>",
                SwingConstants.CENTER);
        introduction.setFont(introduction.getFont().deriveFont(16f));

        JButton manageData = new JButton("Manage Data");
        manageData.setFont(manageData.getFont().deriveFont(Font.BOLD, 20f));
        manageData.addActionListener(event -> cardLayout.show(cards, DATA));

        JButton runReports = new JButton("Run Reports");
        runReports.setFont(runReports.getFont().deriveFont(Font.BOLD, 20f));
        runReports.addActionListener(event -> openScreen(ReportManagementFrame::new));

        JPanel choices = new JPanel(new GridLayout(1, 2, 18, 18));
        choices.add(createChoicePanel(manageData, "Add members, manage events and projects, "
                + "update branch teams, and more."));
        choices.add(createChoicePanel(runReports, "Choose from seven saved queries and view "
                + "their results in a table."));

        JPanel center = new JPanel(new BorderLayout(12, 24));
        center.add(introduction, BorderLayout.NORTH);
        center.add(choices, BorderLayout.CENTER);
        panel.add(center, BorderLayout.CENTER);
        return panel;
    }

    private JPanel createDataPanel() {
        JPanel panel = new JPanel(new BorderLayout(12, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

        JLabel heading = new JLabel("Manage Data");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 24f));
        panel.add(heading, BorderLayout.NORTH);

        JPanel screens = new JPanel(new GridLayout(0, 2, 12, 12));
        screens.add(createScreenButton("Members", MemberManagementFrame::new));
        screens.add(createScreenButton("Board Members", BoardMemberManagementFrame::new));
        screens.add(createScreenButton("Events and Attendance", EventManagementFrame::new));
        screens.add(createScreenButton("Project Cycles", ProjectCycleManagementFrame::new));
        screens.add(createScreenButton("Branches and Teams", BranchManagementFrame::new));
        screens.add(createScreenButton("Tasks", TaskManagementFrame::new));
        screens.add(createScreenButton("Documents", DocumentManagementFrame::new));
        panel.add(screens, BorderLayout.CENTER);

        JButton back = new JButton("Back");
        back.addActionListener(event -> cardLayout.show(cards, HOME));
        JPanel footer = new JPanel(new BorderLayout());
        footer.add(back, BorderLayout.WEST);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createChoicePanel(JButton button, String description) {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEtchedBorder(),
                BorderFactory.createEmptyBorder(18, 18, 18, 18)));
        panel.add(button, BorderLayout.CENTER);
        JLabel text = new JLabel("<html><center>" + description + "</center></html>",
                SwingConstants.CENTER);
        panel.add(text, BorderLayout.SOUTH);
        return panel;
    }

    private JButton createScreenButton(String title, Supplier<? extends JFrame> screenFactory) {
        JButton button = new JButton(title);
        button.setFont(button.getFont().deriveFont(16f));
        button.addActionListener(event -> openScreen(screenFactory));
        return button;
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
