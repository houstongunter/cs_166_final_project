package aisc;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.BorderLayout;

/** Shared navigation controls for standalone Swing screens. */
final class ScreenNavigation {

    private ScreenNavigation() {
    }

    static JPanel createBackFooter(JFrame screen) {
        JButton back = new JButton("Back");
        back.addActionListener(event -> screen.dispose());

        JPanel footer = new JPanel(new BorderLayout());
        footer.add(back, BorderLayout.WEST);
        return footer;
    }
}
