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
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** A small GUI for managing project cycles and enrolling participants. */
public final class ProjectCycleManagementFrame extends JFrame {

    private static final String ACTIVE_MEMBERS =
            "SELECT member_id, first_name || ' ' || last_name || ' (#' || member_id || ')' "
          + "FROM member WHERE status = 'Active' ORDER BY first_name, last_name";
    private static final String AVAILABLE_PROJECTS =
            "SELECT pc.project_id, pc.title || ' (' || pc.academic_term || ', ' || pc.status || ')' "
          + "FROM project_cycle pc "
          + "WHERE pc.status IN ('Planned', 'Active') "
          + "AND pc.max_members > (SELECT count(*) FROM participates_in pi WHERE pi.project_id = pc.project_id) "
          + "ORDER BY pc.start_date DESC, pc.title";

    private final EntityDef cycleDef = Entities.projectCycles();
    private final EntityDef participantDef = Entities.participants();
    private final JTextField title = new JTextField(24);
    private final JTextField topicArea = new JTextField(24);
    private final JTextField academicTerm = new JTextField(24);
    private final JTextField startDate = new JTextField(24);
    private final JTextField endDate = new JTextField(24);
    private final JComboBox<String> status = new JComboBox<>(choicesFor(cycleDef, "status"));
    private final JTextField maxMembers = new JTextField(24);
    private final JComboBox<Item> manager = new JComboBox<>();
    private final JComboBox<String> statusEditor = new JComboBox<>(choicesFor(cycleDef, "status"));
    private final JComboBox<Item> participantMember = new JComboBox<>();
    private final JComboBox<Item> participantProject = new JComboBox<>();
    private final JButton addButton = new JButton("Add Project Cycle");
    private final JButton addParticipantButton = new JButton("Add Member to Project");
    private final JButton updateStatusButton = new JButton("Update Status");
    private final JButton refreshButton = new JButton("Refresh");
    private final DefaultTableModel cycleModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable cycleTable = new JTable(cycleModel);
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private SwingWorker<?, ?> activeWorker;
    private boolean connected;
    private boolean busy;

    public ProjectCycleManagementFrame() {
        super("AISC Club Manager - Project Cycles");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(850, 540));
        setSize(1000, 650);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        cycleTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        cycleTable.setAutoCreateRowSorter(true);
        cycleTable.getSelectionModel().addListSelectionListener(event -> updateControls());

        addButton.addActionListener(event -> addProjectCycle());
        addParticipantButton.addActionListener(event -> addParticipant());
        updateStatusButton.addActionListener(event -> updateSelectedStatus());
        refreshButton.addActionListener(event -> refreshCycles("Project cycles refreshed."));

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                Db.cleanup();
            }
        });

        refreshCycles("Connected. Project cycles loaded.");
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Manage Project Cycles");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Add Project Cycle", createAddPanel());
        tabs.addTab("Edit Status", createStatusPanel());
        tabs.addTab("Add Participant", createParticipantPanel());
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

        int row = 0;
        addFormRow(panel, c, row++, "Title *", title, "");
        addFormRow(panel, c, row++, "Topic area", topicArea, "");
        addFormRow(panel, c, row++, "Academic term *", academicTerm, "e.g. Winter 2027");
        addFormRow(panel, c, row++, "Start date *", startDate, "YYYY-MM-DD");
        addFormRow(panel, c, row++, "End date *", endDate, "YYYY-MM-DD");
        addFormRow(panel, c, row++, "Status *", status, "");
        addFormRow(panel, c, row++, "Maximum members *", maxMembers, "Enter a positive whole number");
        addFormRow(panel, c, row++, "Project manager *", manager, "");

        c.gridx = 1;
        c.gridy = row;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addButton, c);
        return panel;
    }

    private JPanel createParticipantPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        addFormRow(panel, c, 0, "Active member *", participantMember, "");
        addFormRow(panel, c, 1, "Open project cycle *", participantProject, "");

        c.gridx = 1;
        c.gridy = 2;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addParticipantButton, c);
        c.gridy = 3;
        c.insets = new Insets(10, 5, 5, 5);
        panel.add(new JLabel("Only Planned or Active cycles with available capacity are listed."), c);
        return panel;
    }

    private JPanel createStatusPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(new JLabel("Select a project cycle to change its status."), BorderLayout.NORTH);
        panel.add(new JScrollPane(cycleTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(8, 0));
        JPanel statusActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        statusActions.add(new JLabel("Selected cycle status:"));
        statusActions.add(statusEditor);
        statusActions.add(updateStatusButton);
        actions.add(statusActions, BorderLayout.CENTER);
        actions.add(refreshButton, BorderLayout.WEST);
        panel.add(actions, BorderLayout.SOUTH);
        updateStatusButton.setEnabled(false);
        statusEditor.setEnabled(false);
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

    private void addProjectCycle() {
        Item selectedManager = (Item) manager.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("title", title.getText());
        raw.put("topic_area", topicArea.getText());
        raw.put("academic_term", academicTerm.getText());
        raw.put("start_date", startDate.getText());
        raw.put("end_date", endDate.getText());
        raw.put("status", status.getSelectedItem());
        raw.put("max_members", maxMembers.getText());
        raw.put("manager_id", selectedManager == null ? null : selectedManager.id);

        final Map<String, Object> values;
        try {
            values = Crud.parse(cycleDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        runTask(() -> Crud.insert(cycleDef, values), key -> {
            clearForm();
            feedback.setText("Project cycle added successfully (ID " + key.get("project_id") + ").");
            refreshCycles(null);
        });
    }

    private void updateSelectedStatus() {
        int selectedViewRow = cycleTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a project cycle to update its status.");
            return;
        }
        int selectedRow = cycleTable.convertRowIndexToModel(selectedViewRow);
        Object id = cycleModel.getValueAt(selectedRow, 0);
        String cycleTitle = String.valueOf(cycleModel.getValueAt(selectedRow, 1));
        int statusColumn = cycleModel.findColumn("Status");
        String oldStatus = String.valueOf(cycleModel.getValueAt(selectedRow, statusColumn));
        String newStatus = String.valueOf(statusEditor.getSelectedItem());
        if (oldStatus.equals(newStatus)) {
            feedback.setText(cycleTitle + " is already " + oldStatus + ".");
            return;
        }

        runTask(() -> Db.update("UPDATE project_cycle SET status = ? WHERE project_id = ?", newStatus, id),
                updated -> {
                    if (updated == 1) {
                        feedback.setText(cycleTitle + " status changed to " + newStatus + ".");
                        refreshCycles(null);
                    } else {
                        feedback.setText("No project cycle was updated; refresh the list and try again.");
                    }
                });
    }

    private void addParticipant() {
        Item selectedMember = (Item) participantMember.getSelectedItem();
        Item selectedProject = (Item) participantProject.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("member_id", selectedMember == null ? null : selectedMember.id);
        raw.put("project_id", selectedProject == null ? null : selectedProject.id);

        final Map<String, Object> values;
        try {
            values = Crud.parse(participantDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        String memberLabel = selectedMember.label;
        String projectLabel = selectedProject.label;
        runTask(() -> Crud.insert(participantDef, values), key -> {
            feedback.setText(memberLabel + " was added to " + projectLabel + ".");
            refreshCycles(null);
        });
    }

    private void refreshCycles(String successMessage) {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            Db.Result cycles = Db.executeQuery(cycleDef.listSql(false), List.of("%%"));
            List<Item> managers = Db.items(Entities.PMS);
            List<Item> activeMembers = Db.items(ACTIVE_MEMBERS);
            List<Item> availableProjects = Db.items(AVAILABLE_PROJECTS);
            return new PageData(cycles, managers, activeMembers, availableProjects);
        }, data -> {
            cycleModel.setDataVector(data.cycles.rows.toArray(new Object[0][]),
                    data.cycles.columns.toArray(new Object[0]));
            manager.removeAllItems();
            for (Item item : data.managers) manager.addItem(item);
            participantMember.removeAllItems();
            for (Item item : data.activeMembers) participantMember.addItem(item);
            participantProject.removeAllItems();
            for (Item item : data.availableProjects) participantProject.addItem(item);
            updateControls();
            if (successMessage != null) {
                feedback.setText(successMessage + " (" + data.cycles.rows.size() + " cycles).");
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
        title.setEnabled(!busy);
        topicArea.setEnabled(!busy);
        academicTerm.setEnabled(!busy);
        startDate.setEnabled(!busy);
        endDate.setEnabled(!busy);
        status.setEnabled(!busy);
        maxMembers.setEnabled(!busy);
        manager.setEnabled(!busy);
        participantMember.setEnabled(!busy);
        participantProject.setEnabled(!busy);
        addButton.setEnabled(!busy);
        addParticipantButton.setEnabled(!busy);
        refreshButton.setEnabled(!busy);
        cycleTable.setEnabled(!busy);
        updateControls();
    }

    private void updateControls() {
        boolean hasSelection = cycleTable.getSelectedRow() >= 0;
        boolean canAdd = manager.getItemCount() > 0;
        boolean canAddParticipant =
                participantMember.getItemCount() > 0 && participantProject.getItemCount() > 0;
        addButton.setEnabled(!busy && activeWorker == null && canAdd);
        manager.setEnabled(!busy && canAdd);
        participantMember.setEnabled(!busy && participantMember.getItemCount() > 0);
        participantProject.setEnabled(!busy && participantProject.getItemCount() > 0);
        addParticipantButton.setEnabled(!busy && activeWorker == null && canAddParticipant);
        updateStatusButton.setEnabled(!busy && activeWorker == null && hasSelection);
        statusEditor.setEnabled(!busy && hasSelection);
        if (hasSelection) {
            int row = cycleTable.convertRowIndexToModel(cycleTable.getSelectedRow());
            int statusColumn = cycleModel.findColumn("Status");
            statusEditor.setSelectedItem(String.valueOf(cycleModel.getValueAt(row, statusColumn)));
        }
    }

    private void clearForm() {
        title.setText("");
        topicArea.setText("");
        academicTerm.setText("");
        startDate.setText("");
        endDate.setText("");
        status.setSelectedIndex(0);
        maxMembers.setText("");
    }

    private void showValidationErrors(Crud.ValidationException exception) {
        StringBuilder message = new StringBuilder("Please correct the following:\n");
        for (String problem : exception.problems) message.append("\n\u2022 ").append(problem);
        feedback.setText("Please correct the project cycle information.");
        JOptionPane.showMessageDialog(this, message.toString(),
                "Project cycle information needs attention", JOptionPane.WARNING_MESSAGE);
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

    private static String[] choicesFor(EntityDef def, String column) {
        for (Field field : def.fields) {
            if (field.column.equals(column)) return field.choices;
        }
        throw new IllegalArgumentException("No choices defined for " + column);
    }

    private static final class PageData {
        final Db.Result cycles;
        final List<Item> managers;
        final List<Item> activeMembers;
        final List<Item> availableProjects;

        PageData(Db.Result cycles, List<Item> managers,
                 List<Item> activeMembers, List<Item> availableProjects) {
            this.cycles = cycles;
            this.managers = managers;
            this.activeMembers = activeMembers;
            this.availableProjects = availableProjects;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ProjectCycleManagementFrame().setVisible(true));
    }
}
