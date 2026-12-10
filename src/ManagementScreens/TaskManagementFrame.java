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

/** A GUI for creating tasks and assigning board members to them. */
public final class TaskManagementFrame extends JFrame {

    private final EntityDef taskDef = Entities.tasks();
    private final JTextField title = new JTextField(24);
    private final JTextField dueDate = new JTextField(24);
    private final JComboBox<String> priority = new JComboBox<>(choicesFor(taskDef, "priority"));
    private final JComboBox<String> status = new JComboBox<>(choicesFor(taskDef, "status"));
    private final JComboBox<Item> assignedBy = new JComboBox<>();
    private final JComboBox<Item> assignedTo = new JComboBox<>();
    private final JLabel selectedTask = new JLabel("Select a task from the list.");
    private final JComboBox<String> editPriority = new JComboBox<>(choicesFor(taskDef, "priority"));
    private final JComboBox<String> editStatus = new JComboBox<>(choicesFor(taskDef, "status"));
    private final JTextField editDueDate = new JTextField(24);
    private final JButton addButton = new JButton("Create Task");
    private final JButton updateButton = new JButton("Save Task Changes");
    private final JButton refreshButton = new JButton("Refresh");
    private final DefaultTableModel taskModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable taskTable = new JTable(taskModel);
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private SwingWorker<?, ?> activeWorker;
    private boolean connected;
    private boolean busy;

    public TaskManagementFrame() {
        super("AISC Club Manager - Tasks");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(850, 540));
        setSize(1000, 620);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        taskTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        taskTable.setAutoCreateRowSorter(true);
        taskTable.getSelectionModel().addListSelectionListener(event -> loadSelectedTask());
        addButton.addActionListener(event -> createTask());
        updateButton.addActionListener(event -> updateSelectedTask());
        refreshButton.addActionListener(event -> refreshTasks("Task list refreshed."));

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                Db.cleanup();
            }
        });

        refreshTasks("Connected. Tasks loaded.");
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Manage Tasks");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Create Task", createTaskPanel());
        tabs.addTab("Tasks", createListPanel());
        content.add(tabs, BorderLayout.CENTER);
        content.add(ScreenNavigation.createBackFooter(this), BorderLayout.SOUTH);
        return content;
    }

    private JPanel createTaskPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;
        addFormRow(panel, c, row++, "Title *", title, "");
        addFormRow(panel, c, row++, "Due date", dueDate, "YYYY-MM-DD (optional)");
        addFormRow(panel, c, row++, "Priority", priority, "");
        addFormRow(panel, c, row++, "Status", status, "");
        addFormRow(panel, c, row++, "Assigned by *", assignedBy, "Board member");
        addFormRow(panel, c, row++, "Assigned to *", assignedTo, "Board member");

        c.gridx = 1;
        c.gridy = row;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addButton, c);
        c.gridy = row + 1;
        c.insets = new Insets(10, 5, 5, 5);
        panel.add(new JLabel("Board-member terms are checked against the due date (or today if none is entered)."), c);
        return panel;
    }

    private JPanel createListPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(new JLabel("Select a task to edit its status, priority, and due date."),
                BorderLayout.NORTH);
        panel.add(new JScrollPane(taskTable), BorderLayout.CENTER);

        JPanel editPanel = new JPanel(new GridBagLayout());
        editPanel.setBorder(BorderFactory.createTitledBorder("Edit selected task"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.weightx = 1;
        editPanel.add(selectedTask, c);

        c.gridwidth = 1;
        addFormRow(editPanel, c, 1, "Status", editStatus, "");
        addFormRow(editPanel, c, 2, "Priority", editPriority, "");
        addFormRow(editPanel, c, 3, "Due date", editDueDate, "YYYY-MM-DD (blank = none)");

        c.gridx = 1;
        c.gridy = 4;
        c.weightx = 1;
        c.insets = new Insets(10, 5, 5, 5);
        editPanel.add(updateButton, c);

        JPanel actions = new JPanel(new BorderLayout());
        actions.add(refreshButton, BorderLayout.WEST);
        c.gridx = 0;
        c.gridy = 5;
        c.gridwidth = 3;
        c.weightx = 1;
        editPanel.add(actions, c);

        panel.add(editPanel, BorderLayout.SOUTH);
        updateButton.setEnabled(false);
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

    private void createTask() {
        Item selectedAssigner = (Item) assignedBy.getSelectedItem();
        Item selectedAssignee = (Item) assignedTo.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("title", title.getText());
        raw.put("due_date", dueDate.getText());
        raw.put("priority", priority.getSelectedItem());
        raw.put("status", status.getSelectedItem());
        raw.put("assigned_by", selectedAssigner == null ? null : selectedAssigner.id);
        raw.put("assigned_to", selectedAssignee == null ? null : selectedAssignee.id);

        final Map<String, Object> values;
        try {
            values = Crud.parse(taskDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        runTask(() -> Crud.insert(taskDef, values), key -> {
            feedback.setText("Task created successfully (ID " + key.get("task_id") + ").");
            clearForm();
            refreshTasks(null);
        });
    }

    private void loadSelectedTask() {
        int selectedViewRow = taskTable.getSelectedRow();
        if (selectedViewRow < 0) {
            selectedTask.setText("Select a task from the list.");
            editStatus.setSelectedItem("To Do");
            editPriority.setSelectedItem("Medium");
            editDueDate.setText("");
            updateControls();
            return;
        }

        int selectedRow = taskTable.convertRowIndexToModel(selectedViewRow);
        Object id = taskModel.getValueAt(selectedRow, 0);
        Object titleValue = taskModel.getValueAt(selectedRow, 1);
        selectedTask.setText(titleValue + " (task ID " + id + ")");
        editDueDate.setText(valueOrBlank(taskModel.getValueAt(selectedRow,
                taskModel.findColumn("Due Date"))));
        editPriority.setSelectedItem(taskModel.getValueAt(selectedRow,
                taskModel.findColumn("Priority")));
        editStatus.setSelectedItem(taskModel.getValueAt(selectedRow,
                taskModel.findColumn("Status")));
        updateControls();
    }

    private void updateSelectedTask() {
        int selectedViewRow = taskTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a task to edit.");
            return;
        }
        int selectedRow = taskTable.convertRowIndexToModel(selectedViewRow);
        Object id = taskModel.getValueAt(selectedRow, 0);

        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("task_id", id);
        raw.put("title", taskModel.getValueAt(selectedRow, 1));
        raw.put("due_date", editDueDate.getText());
        raw.put("priority", editPriority.getSelectedItem());
        raw.put("status", editStatus.getSelectedItem());
        raw.put("assigned_by", findBoardMemberId(
                taskModel.getValueAt(selectedRow, taskModel.findColumn("Assigned By Name"))));
        raw.put("assigned_to", findBoardMemberId(
                taskModel.getValueAt(selectedRow, taskModel.findColumn("Assigned To Name"))));

        final Map<String, Object> values;
        try {
            values = Crud.parse(taskDef, raw, false);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        Map<String, Object> key = new LinkedHashMap<>();
        key.put("task_id", id);
        runTask(() -> Crud.update(taskDef, key, values), updated -> {
            if (updated == 1) {
                feedback.setText(selectedTask.getText() + " was updated.");
                refreshTasks(null);
            } else {
                feedback.setText("No task was updated; refresh the list and try again.");
            }
        });
    }

    private Object findBoardMemberId(Object name) {
        if (name == null) return null;
        for (int i = 0; i < assignedBy.getItemCount(); i++) {
            Item item = assignedBy.getItemAt(i);
            if (item.label.startsWith(name.toString() + " - ")) return item.id;
        }
        return null;
    }

    private String valueOrBlank(Object value) {
        return value == null ? "" : value.toString();
    }

    private void refreshTasks(String successMessage) {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            Db.Result tasks = Db.executeQuery(taskDef.listSql(false), List.of("%%"));
            List<Item> boardMembers = Db.items(Entities.BOARD);
            return new PageData(tasks, boardMembers);
        }, data -> {
            taskModel.setDataVector(data.tasks.rows.toArray(new Object[0][]),
                    data.tasks.columns.toArray(new Object[0]));
            setItems(assignedBy, data.boardMembers);
            setItems(assignedTo, data.boardMembers);
            updateControls();
            if (successMessage != null) {
                feedback.setText(successMessage + " (" + data.tasks.rows.size() + " tasks).");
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
        dueDate.setEnabled(!busy);
        priority.setEnabled(!busy);
        status.setEnabled(!busy);
        assignedBy.setEnabled(!busy);
        assignedTo.setEnabled(!busy);
        addButton.setEnabled(!busy);
        updateButton.setEnabled(!busy && taskTable.getSelectedRow() >= 0);
        refreshButton.setEnabled(!busy);
        taskTable.setEnabled(!busy);
        editPriority.setEnabled(!busy);
        editStatus.setEnabled(!busy);
        editDueDate.setEnabled(!busy);
        updateControls();
    }

    private void updateControls() {
        boolean hasBoardMembers = assignedBy.getItemCount() > 0;
        addButton.setEnabled(!busy && activeWorker == null && hasBoardMembers);
        assignedBy.setEnabled(!busy && hasBoardMembers);
        assignedTo.setEnabled(!busy && assignedTo.getItemCount() > 0);
        boolean hasSelectedTask = taskTable.getSelectedRow() >= 0;
        updateButton.setEnabled(!busy && activeWorker == null && hasSelectedTask);
        editPriority.setEnabled(!busy && hasSelectedTask);
        editStatus.setEnabled(!busy && hasSelectedTask);
        editDueDate.setEnabled(!busy && hasSelectedTask);
    }

    private void clearForm() {
        title.setText("");
        dueDate.setText("");
        priority.setSelectedItem("Medium");
        status.setSelectedItem("To Do");
    }

    private void showValidationErrors(Crud.ValidationException exception) {
        StringBuilder message = new StringBuilder("Please correct the following:\n");
        for (String problem : exception.problems) message.append("\n\u2022 ").append(problem);
        feedback.setText("Please correct the task information.");
        JOptionPane.showMessageDialog(this, message.toString(),
                "Task information needs attention", JOptionPane.WARNING_MESSAGE);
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

    private static void setItems(JComboBox<Item> combo, List<Item> items) {
        combo.removeAllItems();
        for (Item item : items) combo.addItem(item);
    }

    private static final class PageData {
        final Db.Result tasks;
        final List<Item> boardMembers;

        PageData(Db.Result tasks, List<Item> boardMembers) {
            this.tasks = tasks;
            this.boardMembers = boardMembers;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new TaskManagementFrame().setVisible(true));
    }
}
