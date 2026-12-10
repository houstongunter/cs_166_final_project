package aisc;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** A small GUI for adding, updating the status of, and removing AISC members. */
public final class MemberManagementFrame extends JFrame {

    private static final String[] MEMBER_STATUSES = {"Active", "Inactive", "Alumni"};

    private final EntityDef memberDef = Entities.members();
    private final JTextField firstName = new JTextField(24);
    private final JTextField lastName = new JTextField(24);
    private final JTextField email = new JTextField(24);
    private final JTextField major = new JTextField(24);
    private final JTextField graduationDate = new JTextField(24);
    private final JTextField joinDate = new JTextField(24);
    private final JComboBox<String> status = new JComboBox<>(MEMBER_STATUSES);
    private final JComboBox<String> statusEditor = new JComboBox<>(MEMBER_STATUSES);
    private final JButton addButton = new JButton("Add Member");
    private final JButton removeButton = new JButton("Remove Selected Member");
    private final JButton updateStatusButton = new JButton("Update Status");
    private final JButton refreshButton = new JButton("Refresh");
    private final DefaultTableModel memberModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable memberTable = new JTable(memberModel);
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private SwingWorker<?, ?> activeWorker;
    private boolean connected;
    private boolean busy;

    public MemberManagementFrame() {
        super("AISC Club Manager - Members");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(760, 520));
        setSize(900, 600);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        memberTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        memberTable.setAutoCreateRowSorter(true);
        memberTable.getSelectionModel().addListSelectionListener(event -> updateSelectedMemberControls());

        addButton.addActionListener(event -> addMember());
        removeButton.addActionListener(event -> removeSelectedMember());
        updateStatusButton.addActionListener(event -> updateSelectedMemberStatus());
        refreshButton.addActionListener(event -> refreshMembers("Member list refreshed."));

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                Db.cleanup();
            }
        });

        refreshMembers("Connected. Member list loaded.");
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Manage Members");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Add Member", createAddPanel());
        tabs.addTab("Manage Existing Members", createExistingMembersPanel());
        content.add(tabs, BorderLayout.CENTER);
        content.add(ScreenNavigation.createBackFooter(this), BorderLayout.SOUTH);
        return content;
    }

    private JPanel createAddPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 0;

        int row = 0;
        addFormRow(panel, c, row++, "First name *", firstName, "");
        addFormRow(panel, c, row++, "Last name *", lastName, "");
        addFormRow(panel, c, row++, "Email *", email, "");
        addFormRow(panel, c, row++, "Major", major, "");
        addFormRow(panel, c, row++, "Graduation date", graduationDate, "YYYY-MM-DD (optional)");
        addFormRow(panel, c, row++, "Join date", joinDate, "YYYY-MM-DD (blank = today)");
        addFormRow(panel, c, row++, "Status", status, "");

        c.gridx = 1;
        c.gridy = row;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addButton, c);
        return panel;
    }

    private JPanel createExistingMembersPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(new JLabel("Select a member to change their status or remove them. Related records may prevent deletion."),
                BorderLayout.NORTH);
        panel.add(new JScrollPane(memberTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(8, 8));
        JPanel statusActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        statusActions.add(new JLabel("Selected member status:"));
        statusActions.add(statusEditor);
        statusActions.add(updateStatusButton);
        actions.add(statusActions, BorderLayout.NORTH);

        JPanel memberActions = new JPanel(new BorderLayout(8, 0));
        memberActions.add(refreshButton, BorderLayout.WEST);
        memberActions.add(removeButton, BorderLayout.EAST);
        actions.add(memberActions, BorderLayout.SOUTH);
        panel.add(actions, BorderLayout.SOUTH);
        removeButton.setEnabled(false);
        updateStatusButton.setEnabled(false);
        return panel;
    }

    private void addFormRow(JPanel panel, GridBagConstraints c, int row, String label,
                            java.awt.Component input, String hint) {
        c.gridy = row;
        c.gridx = 0;
        c.weightx = 0;
        panel.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        panel.add(input, c);
        if (!hint.isEmpty()) {
            c.gridx = 2;
            c.weightx = 0;
            panel.add(new JLabel(hint), c);
        }
    }

    private void addMember() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("first_name", firstName.getText());
        raw.put("last_name", lastName.getText());
        raw.put("email", email.getText());
        raw.put("major", major.getText());
        raw.put("graduation_date", graduationDate.getText());
        raw.put("join_date", joinDate.getText());
        raw.put("status", status.getSelectedItem());

        final Map<String, Object> values;
        try {
            values = Crud.parse(memberDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        runTask(() -> Crud.insert(memberDef, values), key -> {
            clearForm();
            feedback.setText("Member added successfully (ID " + key.get("member_id") + ").");
            refreshMembers(null);
        });
    }

    private void removeSelectedMember() {
        int selectedViewRow = memberTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a member to remove.");
            return;
        }
        int selectedRow = memberTable.convertRowIndexToModel(selectedViewRow);
        Object id = memberModel.getValueAt(selectedRow, 0);
        Object name = memberModel.getValueAt(selectedRow, 1) + " "
                + memberModel.getValueAt(selectedRow, 2);
        int answer = JOptionPane.showConfirmDialog(this,
                "Remove " + name + " (member ID " + id + ")?\nThis cannot be undone.",
                "Confirm member removal", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        Map<String, Object> key = new LinkedHashMap<>();
        key.put("member_id", id);
        runTask(() -> Crud.delete(memberDef, key), deleted -> {
            if (deleted == 1) {
                feedback.setText("Member " + name + " was removed.");
                refreshMembers(null);
            } else {
                feedback.setText("No member was removed; refresh the list and try again.");
            }
        });
    }

    private void updateSelectedMemberStatus() {
        int selectedViewRow = memberTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a member to update their status.");
            return;
        }
        int selectedRow = memberTable.convertRowIndexToModel(selectedViewRow);
        Object id = memberModel.getValueAt(selectedRow, 0);
        String name = memberModel.getValueAt(selectedRow, 1) + " "
                + memberModel.getValueAt(selectedRow, 2);
        int statusColumn = memberModel.findColumn("Status");
        String oldStatus = String.valueOf(memberModel.getValueAt(selectedRow, statusColumn));
        String newStatus = String.valueOf(statusEditor.getSelectedItem());
        if (oldStatus.equals(newStatus)) {
            feedback.setText(name + "'s status is already " + oldStatus + ".");
            return;
        }

        runTask(() -> Db.update("UPDATE member SET status = ? WHERE member_id = ?", newStatus, id), updated -> {
            if (updated == 1) {
                feedback.setText(name + "'s status was changed to " + newStatus + ".");
                refreshMembers(null);
            } else {
                feedback.setText("No member was updated; refresh the list and try again.");
            }
        });
    }

    private void refreshMembers(String successMessage) {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            return Db.executeQuery(memberDef.listSql(false), List.of("%%"));
        }, result -> {
            memberModel.setDataVector(result.rows.toArray(new Object[0][]),
                    result.columns.toArray(new Object[0]));
            updateSelectedMemberControls();
            if (successMessage != null) {
                feedback.setText(successMessage + " (" + result.rows.size() + " members).");
            }
        });
    }

    private <T> void runTask(Callable<T> task, Consumer<T> onSuccess) {
        if (activeWorker != null) return;
        setBusy(true);
        SwingWorker<T, Void> worker = new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override protected void done() {
                activeWorker = null;
                setBusy(false);
                try {
                    onSuccess.accept(get());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError(exception);
                } catch (ExecutionException exception) {
                    showError(exception.getCause());
                } catch (RuntimeException exception) {
                    showError(exception);
                }
            }
        };
        activeWorker = worker;
        worker.execute();
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        firstName.setEnabled(!busy);
        lastName.setEnabled(!busy);
        email.setEnabled(!busy);
        major.setEnabled(!busy);
        graduationDate.setEnabled(!busy);
        joinDate.setEnabled(!busy);
        status.setEnabled(!busy);
        statusEditor.setEnabled(!busy);
        addButton.setEnabled(!busy);
        updateStatusButton.setEnabled(!busy);
        refreshButton.setEnabled(!busy);
        memberTable.setEnabled(!busy);
        updateSelectedMemberControls();
    }

    private void updateSelectedMemberControls() {
        int selectedViewRow = memberTable.getSelectedRow();
        boolean selected = !busy && activeWorker == null && selectedViewRow >= 0;
        removeButton.setEnabled(selected);
        updateStatusButton.setEnabled(selected);
        statusEditor.setEnabled(selected);
        if (selected) {
            int row = memberTable.convertRowIndexToModel(selectedViewRow);
            int statusColumn = memberModel.findColumn("Status");
            statusEditor.setSelectedItem(String.valueOf(memberModel.getValueAt(row, statusColumn)));
        }
    }

    private void clearForm() {
        firstName.setText("");
        lastName.setText("");
        email.setText("");
        major.setText("");
        graduationDate.setText("");
        joinDate.setText("");
        status.setSelectedItem("Active");
    }

    private void showValidationErrors(Crud.ValidationException exception) {
        StringBuilder message = new StringBuilder("Please correct the following:\n");
        for (String problem : exception.problems) message.append("\n\u2022 ").append(problem);
        feedback.setText("Please correct the member information.");
        JOptionPane.showMessageDialog(this, message.toString(),
                "Member information needs attention", JOptionPane.WARNING_MESSAGE);
    }

    private void showError(Throwable error) {
        String message;
        if (error instanceof SQLException) {
            message = Db.friendly((SQLException) error);
        } else if (error == null || error.getMessage() == null) {
            message = "The operation could not be completed.";
        } else {
            message = error.getMessage();
        }
        feedback.setText("The operation could not be completed.");
        JOptionPane.showMessageDialog(this, message, "Database operation failed",
                JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new MemberManagementFrame().setVisible(true));
    }
}
