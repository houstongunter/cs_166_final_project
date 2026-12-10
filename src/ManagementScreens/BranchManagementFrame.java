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
import javax.swing.JTextArea;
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
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** A GUI for branches, branch leadership, and branch-team membership. */
public final class BranchManagementFrame extends JFrame {

    private static final String ACTIVE_MEMBERS =
            "SELECT member_id, first_name || ' ' || last_name || ' (#' || member_id || ')' "
          + "FROM member WHERE status = 'Active' ORDER BY first_name, last_name";
    private static final String SERVING_NON_PRESIDENT_BOARD_MEMBERS =
            "SELECT b.member_id, m.first_name || ' ' || m.last_name || ' - ' || b.position_title "
          + "FROM board_member b JOIN member m USING (member_id) "
          + "WHERE b.term_start <= CURRENT_DATE "
          + "AND (b.term_end IS NULL OR b.term_end >= CURRENT_DATE) "
          + "AND NOT EXISTS (SELECT 1 FROM president p WHERE p.member_id = b.member_id) "
          + "ORDER BY m.first_name, m.last_name";
    private static final String BRANCH_LEADS =
            "SELECT branch_id, lead_id FROM branch";

    private final EntityDef branchDef = Entities.branches();
    private final EntityDef teamDef = Entities.branchTeams();
    private final JTextField name = new JTextField(24);
    private final JTextArea description = new JTextArea(4, 24);
    private final JComboBox<Item> addBranchLead = new JComboBox<>();
    private final JComboBox<Item> leadBranch = new JComboBox<>();
    private final JComboBox<Item> newLead = new JComboBox<>();
    private final JComboBox<Item> teamBranch = new JComboBox<>();
    private final JComboBox<Item> teamMember = new JComboBox<>();
    private final JButton addBranchButton = new JButton("Add Branch");
    private final JButton deleteBranchButton = new JButton("Delete Selected Branch");
    private final JButton changeLeadButton = new JButton("Save Branch Lead");
    private final JButton addTeamMemberButton = new JButton("Add Member to Branch");
    private final JButton removeTeamMemberButton = new JButton("Remove Selected Membership");
    private final JButton refreshBranchesButton = new JButton("Refresh");
    private final JButton refreshTeamsButton = new JButton("Refresh");
    private final DefaultTableModel branchModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final DefaultTableModel teamModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable branchTable = new JTable(branchModel);
    private final JTable teamTable = new JTable(teamModel);
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private SwingWorker<?, ?> activeWorker;
    private Map<Object, Object> currentLeadsByBranch = new LinkedHashMap<>();
    private boolean connected;
    private boolean busy;

    public BranchManagementFrame() {
        super("AISC Club Manager - Branches");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(850, 540));
        setSize(1000, 650);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        branchTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        branchTable.setAutoCreateRowSorter(true);
        branchTable.getSelectionModel().addListSelectionListener(event -> updateControls());
        teamTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        teamTable.setAutoCreateRowSorter(true);
        teamTable.getSelectionModel().addListSelectionListener(event -> updateControls());
        leadBranch.addActionListener(event -> selectCurrentLead());

        addBranchButton.addActionListener(event -> addBranch());
        deleteBranchButton.addActionListener(event -> deleteSelectedBranch());
        changeLeadButton.addActionListener(event -> changeBranchLead());
        addTeamMemberButton.addActionListener(event -> addTeamMember());
        removeTeamMemberButton.addActionListener(event -> removeSelectedTeamMember());
        refreshBranchesButton.addActionListener(event -> refreshData("Branch list refreshed."));
        refreshTeamsButton.addActionListener(event -> refreshData("Branch teams refreshed."));

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                Db.cleanup();
            }
        });

        refreshData("Connected. Branch data loaded.");
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Manage Branches");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Add Branch", createAddBranchPanel());
        tabs.addTab("Delete Branch", createDeleteBranchPanel());
        tabs.addTab("InChargeOf", createLeadPanel());
        tabs.addTab("BelongsTo", createTeamPanel());
        content.add(tabs, BorderLayout.CENTER);
        content.add(ScreenNavigation.createBackFooter(this), BorderLayout.SOUTH);
        return content;
    }

    private JPanel createAddBranchPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        addFormRow(panel, c, 0, "Branch name *", name, "");
        c.gridy = 1;
        c.gridx = 0;
        c.weightx = 0;
        panel.add(new JLabel("Description"), c);
        c.gridx = 1;
        c.weightx = 1;
        panel.add(new JScrollPane(description), c);
        addFormRow(panel, c, 2, "Branch lead *", addBranchLead, "Serving non-President board member");

        c.gridx = 1;
        c.gridy = 3;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addBranchButton, c);
        return panel;
    }

    private JPanel createDeleteBranchPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(new JLabel("Select a branch to delete. Branches with team memberships cannot be deleted."),
                BorderLayout.NORTH);
        panel.add(new JScrollPane(branchTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(8, 0));
        actions.add(refreshBranchesButton, BorderLayout.WEST);
        actions.add(deleteBranchButton, BorderLayout.EAST);
        panel.add(actions, BorderLayout.SOUTH);
        deleteBranchButton.setEnabled(false);
        return panel;
    }

    private JPanel createLeadPanel() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        addFormRow(panel, c, 0, "Branch *", leadBranch, "");
        addFormRow(panel, c, 1, "New lead *", newLead, "Serving non-President board member");
        c.gridx = 1;
        c.gridy = 2;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(changeLeadButton, c);
        return panel;
    }

    private JPanel createTeamPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel addMembership = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        addMembership.add(new JLabel("Branch:"));
        addMembership.add(teamBranch);
        addMembership.add(new JLabel("Active member:"));
        addMembership.add(teamMember);
        addMembership.add(addTeamMemberButton);
        panel.add(addMembership, BorderLayout.NORTH);
        panel.add(new JScrollPane(teamTable), BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(8, 0));
        actions.add(refreshTeamsButton, BorderLayout.WEST);
        actions.add(removeTeamMemberButton, BorderLayout.EAST);
        panel.add(actions, BorderLayout.SOUTH);
        removeTeamMemberButton.setEnabled(false);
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

    private void addBranch() {
        Item selectedLead = (Item) addBranchLead.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("name", name.getText());
        raw.put("description", description.getText());
        raw.put("lead_id", selectedLead == null ? null : selectedLead.id);

        final Map<String, Object> values;
        try {
            values = Crud.parse(branchDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }
        runTask(() -> Crud.insert(branchDef, values), key -> {
            clearAddForm();
            feedback.setText("Branch added successfully (ID " + key.get("branch_id") + ").");
            refreshData(null);
        });
    }

    private void deleteSelectedBranch() {
        int selectedViewRow = branchTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a branch to delete.");
            return;
        }
        int row = branchTable.convertRowIndexToModel(selectedViewRow);
        Object id = branchModel.getValueAt(row, 0);
        Object branchName = branchModel.getValueAt(row, 1);
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete branch \"" + branchName + "\"?\nThis cannot be undone.",
                "Confirm branch deletion", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        Map<String, Object> key = new LinkedHashMap<>();
        key.put("branch_id", id);
        runTask(() -> Crud.delete(branchDef, key), deleted -> {
            if (deleted == 1) {
                feedback.setText("Branch \"" + branchName + "\" was deleted.");
                refreshData(null);
            } else {
                feedback.setText("No branch was deleted; refresh the list and try again.");
            }
        });
    }

    private void changeBranchLead() {
        Item branch = (Item) leadBranch.getSelectedItem();
        Item lead = (Item) newLead.getSelectedItem();
        if (branch == null || lead == null) {
            feedback.setText("Choose a branch and a board member.");
            return;
        }
        Object currentLead = currentLeadsByBranch.get(branch.id);
        if (Objects.equals(currentLead, lead.id)) {
            feedback.setText(branch.label + " already has that lead.");
            return;
        }
        runTask(() -> Db.update("UPDATE branch SET lead_id = ? WHERE branch_id = ?", lead.id, branch.id),
                updated -> {
                    if (updated == 1) {
                        feedback.setText(lead.label + " is now leading " + branch.label + ".");
                        refreshData(null);
                    } else {
                        feedback.setText("No branch was updated; refresh the list and try again.");
                    }
                });
    }

    private void addTeamMember() {
        Item branch = (Item) teamBranch.getSelectedItem();
        Item member = (Item) teamMember.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("branch_id", branch == null ? null : branch.id);
        raw.put("member_id", member == null ? null : member.id);

        final Map<String, Object> values;
        try {
            values = Crud.parse(teamDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }
        runTask(() -> Crud.insert(teamDef, values), key -> {
            feedback.setText(member.label + " was added to " + branch.label + ".");
            refreshData(null);
        });
    }

    private void removeSelectedTeamMember() {
        int selectedViewRow = teamTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a branch-team membership to remove.");
            return;
        }
        int row = teamTable.convertRowIndexToModel(selectedViewRow);
        Object memberId = teamModel.getValueAt(row, 0);
        Object branchId = teamModel.getValueAt(row, 1);
        Object memberName = teamModel.getValueAt(row, 3);
        Object branchName = teamModel.getValueAt(row, 2);
        int answer = JOptionPane.showConfirmDialog(this,
                "Remove " + memberName + " from " + branchName + "?",
                "Confirm team membership removal", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        Map<String, Object> key = new LinkedHashMap<>();
        key.put("member_id", memberId);
        key.put("branch_id", branchId);
        runTask(() -> Crud.delete(teamDef, key), deleted -> {
            if (deleted == 1) {
                feedback.setText(memberName + " was removed from " + branchName + ".");
                refreshData(null);
            } else {
                feedback.setText("No team membership was removed; refresh and try again.");
            }
        });
    }

    private void refreshData(String successMessage) {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            Db.Result branches = Db.executeQuery(branchDef.listSql(false), List.of("%%"));
            Db.Result teams = Db.executeQuery(teamDef.listSql(false), List.of("%%"));
            List<Item> branchChoices = Db.items(Entities.BRANCHES);
            List<Item> boardMembers = Db.items(SERVING_NON_PRESIDENT_BOARD_MEMBERS);
            List<Item> activeMembers = Db.items(ACTIVE_MEMBERS);
            Db.Result leadRows = Db.executeQuery(BRANCH_LEADS, List.of());
            Map<Object, Object> currentLeads = new LinkedHashMap<>();
            for (Object[] leadRow : leadRows.rows) currentLeads.put(leadRow[0], leadRow[1]);
            return new PageData(branches, teams, branchChoices, boardMembers, activeMembers, currentLeads);
        }, data -> {
            branchModel.setDataVector(data.branches.rows.toArray(new Object[0][]),
                    data.branches.columns.toArray(new Object[0]));
            teamModel.setDataVector(data.teams.rows.toArray(new Object[0][]),
                    data.teams.columns.toArray(new Object[0]));
            currentLeadsByBranch = data.currentLeads;
            setItems(leadBranch, data.branchChoices);
            setItems(teamBranch, data.branchChoices);
            setItems(addBranchLead, data.boardMembers);
            setItems(newLead, data.boardMembers);
            setItems(teamMember, data.activeMembers);
            selectCurrentLead();
            updateControls();
            if (successMessage != null) {
                feedback.setText(successMessage + " (" + data.branches.rows.size() + " branches).");
            }
        });
    }

    private void selectCurrentLead() {
        Item branch = (Item) leadBranch.getSelectedItem();
        Object leadId = branch == null ? null : currentLeadsByBranch.get(branch.id);
        if (leadId != null) {
            for (int i = 0; i < newLead.getItemCount(); i++) {
                if (Objects.equals(newLead.getItemAt(i).id, leadId)) {
                    newLead.setSelectedIndex(i);
                    break;
                }
            }
        }
        updateControls();
    }

    private static void setItems(JComboBox<Item> combo, List<Item> items) {
        combo.removeAllItems();
        for (Item item : items) combo.addItem(item);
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
        name.setEnabled(!busy);
        description.setEnabled(!busy);
        addBranchLead.setEnabled(!busy);
        leadBranch.setEnabled(!busy);
        newLead.setEnabled(!busy);
        teamBranch.setEnabled(!busy);
        teamMember.setEnabled(!busy);
        addBranchButton.setEnabled(!busy);
        deleteBranchButton.setEnabled(!busy);
        changeLeadButton.setEnabled(!busy);
        addTeamMemberButton.setEnabled(!busy);
        removeTeamMemberButton.setEnabled(!busy);
        refreshBranchesButton.setEnabled(!busy);
        refreshTeamsButton.setEnabled(!busy);
        branchTable.setEnabled(!busy);
        teamTable.setEnabled(!busy);
        updateControls();
    }

    private void updateControls() {
        boolean hasBranch = leadBranch.getItemCount() > 0;
        boolean hasTeamOptions = teamBranch.getItemCount() > 0 && teamMember.getItemCount() > 0;
        boolean canDeleteBranch = branchTable.getSelectedRow() >= 0;
        boolean canRemoveMember = teamTable.getSelectedRow() >= 0;
        addBranchButton.setEnabled(!busy && activeWorker == null && addBranchLead.getItemCount() > 0);
        deleteBranchButton.setEnabled(!busy && activeWorker == null && canDeleteBranch);
        changeLeadButton.setEnabled(!busy && activeWorker == null && hasBranch && newLead.getItemCount() > 0);
        leadBranch.setEnabled(!busy && hasBranch);
        newLead.setEnabled(!busy && newLead.getItemCount() > 0);
        addTeamMemberButton.setEnabled(!busy && activeWorker == null && hasTeamOptions);
        teamBranch.setEnabled(!busy && teamBranch.getItemCount() > 0);
        teamMember.setEnabled(!busy && teamMember.getItemCount() > 0);
        removeTeamMemberButton.setEnabled(!busy && activeWorker == null && canRemoveMember);
    }

    private void clearAddForm() {
        name.setText("");
        description.setText("");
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

    private static final class PageData {
        final Db.Result branches;
        final Db.Result teams;
        final List<Item> branchChoices;
        final List<Item> boardMembers;
        final List<Item> activeMembers;
        final Map<Object, Object> currentLeads;

        PageData(Db.Result branches, Db.Result teams, List<Item> branchChoices,
                 List<Item> boardMembers, List<Item> activeMembers, Map<Object, Object> currentLeads) {
            this.branches = branches;
            this.teams = teams;
            this.branchChoices = branchChoices;
            this.boardMembers = boardMembers;
            this.activeMembers = activeMembers;
            this.currentLeads = currentLeads;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new BranchManagementFrame().setVisible(true));
    }
}
