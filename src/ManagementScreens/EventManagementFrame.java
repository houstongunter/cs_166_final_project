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

/** A small GUI for managing events and recording event attendance. */
public final class EventManagementFrame extends JFrame {

    private static final String ACTIVE_MEMBERS =
            "SELECT member_id, first_name || ' ' || last_name || ' (#' || member_id || ')' "
          + "FROM member WHERE status = 'Active' ORDER BY first_name, last_name";

    private final EntityDef eventDef = Entities.events();
    private final EntityDef attendanceDef = Entities.attendance();
    private final JTextField title = new JTextField(24);
    private final JComboBox<String> eventType =
            new JComboBox<>(choicesFor(eventDef, "event_type"));
    private final JTextField academicTerm = new JTextField(24);
    private final JTextField location = new JTextField(24);
    private final JTextField startTime = new JTextField(24);
    private final JTextField endTime = new JTextField(24);
    private final JComboBox<Item> runner = new JComboBox<>();
    private final JComboBox<Item> attendanceMember = new JComboBox<>();
    private final JComboBox<Item> attendanceEvent = new JComboBox<>();
    private final JTextField checkInTime = new JTextField(24);
    private final JButton addButton = new JButton("Add Event");
    private final JButton addAttendanceButton = new JButton("Record Attendance");
    private final JButton deleteButton = new JButton("Delete Selected Event");
    private final JButton refreshButton = new JButton("Refresh");
    private final DefaultTableModel eventModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable eventTable = new JTable(eventModel);
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private SwingWorker<?, ?> activeWorker;
    private boolean connected;
    private boolean busy;

    public EventManagementFrame() {
        super("AISC Club Manager - Events");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(850, 540));
        setSize(1000, 650);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        eventTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        eventTable.setAutoCreateRowSorter(true);
        eventTable.getSelectionModel().addListSelectionListener(event -> updateControls());

        addButton.addActionListener(event -> addEvent());
        addAttendanceButton.addActionListener(event -> recordAttendance());
        deleteButton.addActionListener(event -> deleteSelectedEvent());
        refreshButton.addActionListener(event -> refreshEvents("Event list refreshed."));

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                Db.cleanup();
            }
        });

        refreshEvents("Connected. Event list loaded.");
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Manage Events");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Add Event", createAddPanel());
        tabs.addTab("Record Attendance", createAttendancePanel());
        tabs.addTab("Delete Event", createDeletePanel());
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
        addFormRow(panel, c, row++, "Type *", eventType, "");
        addFormRow(panel, c, row++, "Academic term *", academicTerm, "e.g. Winter 2027");
        addFormRow(panel, c, row++, "Location *", location, "");
        addFormRow(panel, c, row++, "Starts *", startTime, "YYYY-MM-DD HH:MM");
        addFormRow(panel, c, row++, "Ends *", endTime, "YYYY-MM-DD HH:MM");
        addFormRow(panel, c, row++, "Run by *", runner, "Board member");

        c.gridx = 1;
        c.gridy = row;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addButton, c);
        return panel;
    }

    private JPanel createAttendancePanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;
        addFormRow(panel, c, row++, "Member *", attendanceMember, "Active members only");
        addFormRow(panel, c, row++, "Event *", attendanceEvent, "");
        addFormRow(panel, c, row++, "Checked in at", checkInTime, "YYYY-MM-DD HH:MM (blank = now)");

        c.gridx = 1;
        c.gridy = row++;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addAttendanceButton, c);

        c.gridx = 1;
        c.gridy = row;
        c.weightx = 1;
        c.insets = new Insets(10, 5, 5, 5);
        panel.add(new JLabel("Check-in time must fall during the selected event."), c);
        return panel;
    }

    private JPanel createDeletePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(new JLabel("Select an event to delete. Events with check-ins cannot be deleted."),
                BorderLayout.NORTH);
        panel.add(new JScrollPane(eventTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(8, 0));
        actions.add(refreshButton, BorderLayout.WEST);
        actions.add(deleteButton, BorderLayout.EAST);
        panel.add(actions, BorderLayout.SOUTH);
        deleteButton.setEnabled(false);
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

    private void addEvent() {
        Item selectedRunner = (Item) runner.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("title", title.getText());
        raw.put("event_type", eventType.getSelectedItem());
        raw.put("academic_term", academicTerm.getText());
        raw.put("location", location.getText());
        raw.put("start_time", startTime.getText());
        raw.put("end_time", endTime.getText());
        raw.put("runner_id", selectedRunner == null ? null : selectedRunner.id);

        final Map<String, Object> values;
        try {
            values = Crud.parse(eventDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        runTask(() -> Crud.insert(eventDef, values), key -> {
            clearForm();
            feedback.setText("Event added successfully (ID " + key.get("event_id") + ").");
            refreshEvents(null);
        });
    }

    private void deleteSelectedEvent() {
        int selectedViewRow = eventTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select an event to delete.");
            return;
        }
        int selectedRow = eventTable.convertRowIndexToModel(selectedViewRow);
        Object id = eventModel.getValueAt(selectedRow, 0);
        Object eventTitle = eventModel.getValueAt(selectedRow, 1);
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete \"" + eventTitle + "\" (event ID " + id + ")?\nThis cannot be undone.",
                "Confirm event deletion", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        Map<String, Object> key = new LinkedHashMap<>();
        key.put("event_id", id);
        runTask(() -> Crud.delete(eventDef, key), deleted -> {
            if (deleted == 1) {
                feedback.setText("Event \"" + eventTitle + "\" was deleted.");
                refreshEvents(null);
            } else {
                feedback.setText("No event was deleted; refresh the list and try again.");
            }
        });
    }

    private void recordAttendance() {
        Item selectedMember = (Item) attendanceMember.getSelectedItem();
        Item selectedEvent = (Item) attendanceEvent.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("member_id", selectedMember == null ? null : selectedMember.id);
        raw.put("event_id", selectedEvent == null ? null : selectedEvent.id);
        raw.put("check_in_time", checkInTime.getText());

        final Map<String, Object> values;
        try {
            values = Crud.parse(attendanceDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        runTask(() -> Crud.insert(attendanceDef, values), key -> {
            checkInTime.setText("");
            feedback.setText("Attendance recorded for member " + key.get("member_id")
                    + " at event " + key.get("event_id") + ".");
            refreshEvents(null);
        });
    }

    private void refreshEvents(String successMessage) {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            Db.Result events = Db.executeQuery(eventDef.listSql(false), List.of("%%"));
            List<Item> boardMembers = Db.items(Entities.BOARD);
            List<Item> members = Db.items(ACTIVE_MEMBERS);
            List<Item> attendanceEvents = Db.items(Entities.EVENTS);
            return new PageData(events, boardMembers, members, attendanceEvents);
        }, data -> {
            eventModel.setDataVector(data.events.rows.toArray(new Object[0][]),
                    data.events.columns.toArray(new Object[0]));
            runner.removeAllItems();
            for (Item item : data.boardMembers) runner.addItem(item);
            attendanceMember.removeAllItems();
            for (Item item : data.members) attendanceMember.addItem(item);
            attendanceEvent.removeAllItems();
            for (Item item : data.attendanceEvents) attendanceEvent.addItem(item);
            updateControls();
            if (successMessage != null) {
                feedback.setText(successMessage + " (" + data.events.rows.size() + " events).");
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
        eventType.setEnabled(!busy);
        academicTerm.setEnabled(!busy);
        location.setEnabled(!busy);
        startTime.setEnabled(!busy);
        endTime.setEnabled(!busy);
        runner.setEnabled(!busy);
        attendanceMember.setEnabled(!busy);
        attendanceEvent.setEnabled(!busy);
        checkInTime.setEnabled(!busy);
        addButton.setEnabled(!busy);
        addAttendanceButton.setEnabled(!busy);
        refreshButton.setEnabled(!busy);
        eventTable.setEnabled(!busy);
        updateControls();
    }

    private void updateControls() {
        boolean hasRunner = runner.getItemCount() > 0;
        boolean canRecordAttendance =
                attendanceMember.getItemCount() > 0 && attendanceEvent.getItemCount() > 0;
        addButton.setEnabled(!busy && activeWorker == null && hasRunner);
        runner.setEnabled(!busy && hasRunner);
        attendanceMember.setEnabled(!busy && attendanceMember.getItemCount() > 0);
        attendanceEvent.setEnabled(!busy && attendanceEvent.getItemCount() > 0);
        checkInTime.setEnabled(!busy);
        addAttendanceButton.setEnabled(!busy && activeWorker == null && canRecordAttendance);
        deleteButton.setEnabled(!busy && activeWorker == null && eventTable.getSelectedRow() >= 0);
    }

    private void clearForm() {
        title.setText("");
        eventType.setSelectedIndex(0);
        academicTerm.setText("");
        location.setText("");
        startTime.setText("");
        endTime.setText("");
    }

    private void showValidationErrors(Crud.ValidationException exception) {
        StringBuilder message = new StringBuilder("Please correct the following:\n");
        for (String problem : exception.problems) message.append("\n\u2022 ").append(problem);
        feedback.setText("Please correct the form information.");
        JOptionPane.showMessageDialog(this, message.toString(),
                "Form information needs attention", JOptionPane.WARNING_MESSAGE);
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
        final Db.Result events;
        final List<Item> boardMembers;
        final List<Item> members;
        final List<Item> attendanceEvents;

        PageData(Db.Result events, List<Item> boardMembers,
                 List<Item> members, List<Item> attendanceEvents) {
            this.events = events;
            this.boardMembers = boardMembers;
            this.members = members;
            this.attendanceEvents = attendanceEvents;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new EventManagementFrame().setVisible(true));
    }
}
