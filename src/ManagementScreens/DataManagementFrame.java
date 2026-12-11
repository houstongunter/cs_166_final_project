package aisc;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Supplier;

public final class DataManagementFrame extends JFrame {

    public DataManagementFrame() {
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(820, 540);
        setLocationRelativeTo(null);

        add(createDataPanel());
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
        back.addActionListener(event -> dispose());
        JPanel footer = new JPanel(new BorderLayout());
        footer.add(back, BorderLayout.WEST);
        panel.add(footer, BorderLayout.SOUTH);
        return panel;
    }

    private JButton createScreenButton(String title, Supplier<? extends JFrame> screenFactory) {
        JButton button = new JButton(title);
        button.setFont(button.getFont().deriveFont(16f));
        button.addActionListener(event -> openScreen(screenFactory));
        return button;
    }

    // duplicated code but didnt feel like making a whole file for utility functions lol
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
}
