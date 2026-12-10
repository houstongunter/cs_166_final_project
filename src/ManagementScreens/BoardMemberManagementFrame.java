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

/** A GUI for adding a member to the board. */
public final class BoardMemberManagementFrame extends JFrame {

    private final EntityDef boardDef = Entities.boardMembers();
    private final JComboBox<Item> member = new JComboBox<>();
    private final JTextField positionTitle = new JTextField(24);
    private final JTextField termStart = new JTextField(24);
    private final JTextField termEnd = new JTextField(24);
    private final JLabel selectedMember = new JLabel("Select a board member from the list.");
    private final JTextField editPositionTitle = new JTextField(24);
    private final JTextField editTermStart = new JTextField(24);
    private final JTextField editTermEnd = new JTextField(24);
    private final JButton addButton = new JButton("Add Board Member");
    private final JButton updateButton = new JButton("Save Board Member");
    private final JButton refreshButton = new JButton("Refresh");
    private final DefaultTableModel boardModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable boardTable = new JTable(boardModel);
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private SwingWorker<?, ?> activeWorker;
    private boolean connected;
    private boolean busy;

    public BoardMemberManagementFrame() {
        super("AISC Club Manager - Board Members");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(800, 520));
        setSize(950, 600);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        boardTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        boardTable.setAutoCreateRowSorter(true);
        boardTable.getSelectionModel().addListSelectionListener(event -> loadSelectedBoardMember());
        refreshButton.addActionListener(event -> refreshBoard("Board list refreshed."));
        addButton.addActionListener(event -> addBoardMember());
        updateButton.addActionListener(event -> updateSelectedBoardMember());

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                Db.cleanup();
            }
        });

        refreshBoard("Connected. Board members loaded.");
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Manage Board Members");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Add Board Member", createAddPanel());
        tabs.addTab("Board Members", createListPanel());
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

        addFormRow(panel, c, 0, "Member *", member, "");
        addFormRow(panel, c, 1, "Position title *", positionTitle, "Up to 60 characters");
        addFormRow(panel, c, 2, "Term starts *", termStart, "YYYY-MM-DD");
        addFormRow(panel, c, 3, "Term ends", termEnd, "YYYY-MM-DD (blank = still serving)");

        c.gridx = 1;
        c.gridy = 4;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addButton, c);
        c.gridy = 5;
        c.insets = new Insets(10, 5, 5, 5);
        panel.add(new JLabel("Add a board member here, then choose them as an event runner on the Events page."),
                c);
        return panel;
    }

    private JPanel createListPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(new JLabel("Select a board member to edit their details."),
                BorderLayout.NORTH);
        panel.add(new JScrollPane(boardTable), BorderLayout.CENTER);

        JPanel editPanel = new JPanel(new GridBagLayout());
        editPanel.setBorder(BorderFactory.createTitledBorder("Edit selected board member"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.weightx = 1;
        editPanel.add(selectedMember, c);

        c.gridwidth = 1;
        addFormRow(editPanel, c, 1, "Position title *", editPositionTitle, "");
        addFormRow(editPanel, c, 2, "Term starts *", editTermStart, "YYYY-MM-DD");
        addFormRow(editPanel, c, 3, "Term ends", editTermEnd, "YYYY-MM-DD (blank = still serving)");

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

    private void addBoardMember() {
        Item selectedMember = (Item) member.getSelectedItem();
        String title = positionTitle.getText().trim();
        if ("President".equalsIgnoreCase(title)) {
            JOptionPane.showMessageDialog(this,
                    "Use the presidency handover workflow to make someone President.",
                    "Use presidency handover", JOptionPane.WARNING_MESSAGE);
            return;
        }

        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("member_id", selectedMember == null ? null : selectedMember.id);
        raw.put("position_title", positionTitle.getText());
        raw.put("term_start", termStart.getText());
        raw.put("term_end", termEnd.getText());

        final Map<String, Object> values;
        try {
            values = Crud.parse(boardDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        runTask(() -> Crud.insert(boardDef, values), key -> {
            feedback.setText(selectedMember.label + " was added to the board (ID "
                    + key.get("member_id") + ").");
            clearForm();
            refreshBoard(null);
        });
    }

    private void loadSelectedBoardMember() {
        int selectedViewRow = boardTable.getSelectedRow();
        if (selectedViewRow < 0) {
            selectedMember.setText("Select a board member from the list.");
            editPositionTitle.setText("");
            editTermStart.setText("");
            editTermEnd.setText("");
            updateControls();
            return;
        }

        int selectedRow = boardTable.convertRowIndexToModel(selectedViewRow);
        Object id = boardModel.getValueAt(selectedRow, 0);
        Object name = boardModel.getValueAt(selectedRow, 1);
        selectedMember.setText(name + " (member ID " + id + ")");
        editPositionTitle.setText(String.valueOf(boardModel.getValueAt(selectedRow,
                boardModel.findColumn("Position Title"))));
        editTermStart.setText(String.valueOf(boardModel.getValueAt(selectedRow,
                boardModel.findColumn("Term Start"))));
        editTermEnd.setText(valueOrBlank(boardModel.getValueAt(selectedRow,
                boardModel.findColumn("Term End"))));
        updateControls();
    }

    private void updateSelectedBoardMember() {
        int selectedViewRow = boardTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a board member to edit.");
            return;
        }
        int selectedRow = boardTable.convertRowIndexToModel(selectedViewRow);
        Object id = boardModel.getValueAt(selectedRow, 0);
        String oldTitle = String.valueOf(boardModel.getValueAt(selectedRow,
                boardModel.findColumn("Position Title")));
        String newTitle = editPositionTitle.getText().trim();
        if ("President".equalsIgnoreCase(newTitle) && !"President".equalsIgnoreCase(oldTitle)) {
            JOptionPane.showMessageDialog(this,
                    "Use the presidency handover workflow to make someone President.",
                    "Use presidency handover", JOptionPane.WARNING_MESSAGE);
            return;
        }

        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("member_id", id);
        raw.put("position_title", editPositionTitle.getText());
        raw.put("term_start", editTermStart.getText());
        raw.put("term_end", editTermEnd.getText());
        final Map<String, Object> values;
        try {
            values = Crud.parse(boardDef, raw, false);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        Map<String, Object> key = new LinkedHashMap<>();
        key.put("member_id", id);
        runTask(() -> Crud.update(boardDef, key, values), updated -> {
            if (updated == 1) {
                feedback.setText(selectedMember.getText() + " was updated.");
                refreshBoard(null);
            } else {
                feedback.setText("No board member was updated; refresh the list and try again.");
            }
        });
    }

    private String valueOrBlank(Object value) {
        return value == null ? "" : value.toString();
    }

    private void refreshBoard(String successMessage) {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            Db.Result board = Db.executeQuery(boardDef.listSql(false), List.of("%%"));
            List<Item> members = Db.items(Entities.MEMBERS);
            return new PageData(board, members);
        }, data -> {
            boardModel.setDataVector(data.board.rows.toArray(new Object[0][]),
                    data.board.columns.toArray(new Object[0]));
            member.removeAllItems();
            for (Item item : data.members) member.addItem(item);
            updateControls();
            if (successMessage != null) {
                feedback.setText(successMessage + " (" + data.board.rows.size() + " board records).");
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
        member.setEnabled(!busy);
        positionTitle.setEnabled(!busy);
        termStart.setEnabled(!busy);
        termEnd.setEnabled(!busy);
        addButton.setEnabled(!busy);
        updateButton.setEnabled(!busy && boardTable.getSelectedRow() >= 0);
        refreshButton.setEnabled(!busy);
        boardTable.setEnabled(!busy);
        editPositionTitle.setEnabled(!busy);
        editTermStart.setEnabled(!busy);
        editTermEnd.setEnabled(!busy);
        updateControls();
    }

    private void updateControls() {
        boolean hasMembers = member.getItemCount() > 0;
        addButton.setEnabled(!busy && activeWorker == null && hasMembers);
        member.setEnabled(!busy && hasMembers);
        updateButton.setEnabled(!busy && activeWorker == null && boardTable.getSelectedRow() >= 0);
        editPositionTitle.setEnabled(!busy && boardTable.getSelectedRow() >= 0);
        editTermStart.setEnabled(!busy && boardTable.getSelectedRow() >= 0);
        editTermEnd.setEnabled(!busy && boardTable.getSelectedRow() >= 0);
    }

    private void clearForm() {
        positionTitle.setText("");
        termStart.setText("");
        termEnd.setText("");
    }

    private void showValidationErrors(Crud.ValidationException exception) {
        StringBuilder message = new StringBuilder("Please correct the following:\n");
        for (String problem : exception.problems) message.append("\n\u2022 ").append(problem);
        feedback.setText("Please correct the board member information.");
        JOptionPane.showMessageDialog(this, message.toString(),
                "Board member information needs attention", JOptionPane.WARNING_MESSAGE);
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

    private static final class PageData {
        final Db.Result board;
        final List<Item> members;

        PageData(Db.Result board, List<Item> members) {
            this.board = board;
            this.members = members;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new BoardMemberManagementFrame().setVisible(true));
    }
}
