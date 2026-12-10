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

/** A GUI for adding and deleting documents. */
public final class DocumentManagementFrame extends JFrame {

    private final EntityDef documentDef = Entities.documents();
    private final JTextField title = new JTextField(24);
    private final JComboBox<String> documentType =
            new JComboBox<>(choicesFor(documentDef, "document_type"));
    private final JTextField link = new JTextField(24);
    private final JTextField academicYear = new JTextField(24);
    private final JComboBox<Item> uploadedBy = new JComboBox<>();
    private final JButton addButton = new JButton("Add Document");
    private final JButton deleteButton = new JButton("Delete Selected Document");
    private final JButton refreshButton = new JButton("Refresh");
    private final DefaultTableModel documentModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable documentTable = new JTable(documentModel);
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private SwingWorker<?, ?> activeWorker;
    private boolean connected;
    private boolean busy;

    public DocumentManagementFrame() {
        super("AISC Club Manager - Documents");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(850, 540));
        setSize(1000, 620);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        documentTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        documentTable.setAutoCreateRowSorter(true);
        documentTable.getSelectionModel().addListSelectionListener(event -> updateControls());

        addButton.addActionListener(event -> addDocument());
        deleteButton.addActionListener(event -> deleteSelectedDocument());
        refreshButton.addActionListener(event -> refreshDocuments("Document list refreshed."));

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                Db.cleanup();
            }
        });

        refreshDocuments("Connected. Documents loaded.");
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Manage Documents");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Add Document", createAddPanel());
        tabs.addTab("Delete Document", createDeletePanel());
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
        addFormRow(panel, c, row++, "Type *", documentType, "");
        addFormRow(panel, c, row++, "Link *", link, "Must start with http:// or https://");
        addFormRow(panel, c, row++, "Academic year *", academicYear, "e.g. 2026-2027");
        addFormRow(panel, c, row++, "Uploaded by *", uploadedBy, "Board member");

        c.gridx = 1;
        c.gridy = row;
        c.weightx = 1;
        c.insets = new Insets(14, 5, 5, 5);
        panel.add(addButton, c);
        return panel;
    }

    private JPanel createDeletePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        panel.add(new JLabel("Select a document to delete."), BorderLayout.NORTH);
        panel.add(new JScrollPane(documentTable), BorderLayout.CENTER);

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

    private void addDocument() {
        Item selectedUploader = (Item) uploadedBy.getSelectedItem();
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("title", title.getText());
        raw.put("document_type", documentType.getSelectedItem());
        raw.put("link", link.getText());
        raw.put("academic_year", academicYear.getText());
        raw.put("uploaded_by", selectedUploader == null ? null : selectedUploader.id);

        final Map<String, Object> values;
        try {
            values = Crud.parse(documentDef, raw, true);
        } catch (Crud.ValidationException exception) {
            showValidationErrors(exception);
            return;
        }

        runTask(() -> Crud.insert(documentDef, values), key -> {
            clearForm();
            feedback.setText("Document added successfully (ID " + key.get("document_id") + ").");
            refreshDocuments(null);
        });
    }

    private void deleteSelectedDocument() {
        int selectedViewRow = documentTable.getSelectedRow();
        if (selectedViewRow < 0) {
            feedback.setText("Select a document to delete.");
            return;
        }
        int row = documentTable.convertRowIndexToModel(selectedViewRow);
        Object id = documentModel.getValueAt(row, 0);
        Object documentTitle = documentModel.getValueAt(row, 1);
        int answer = JOptionPane.showConfirmDialog(this,
                "Delete \"" + documentTitle + "\" (document ID " + id + ")?\nThis cannot be undone.",
                "Confirm document deletion", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        Map<String, Object> key = new LinkedHashMap<>();
        key.put("document_id", id);
        runTask(() -> Crud.delete(documentDef, key), deleted -> {
            if (deleted == 1) {
                feedback.setText("Document \"" + documentTitle + "\" was deleted.");
                refreshDocuments(null);
            } else {
                feedback.setText("No document was deleted; refresh the list and try again.");
            }
        });
    }

    private void refreshDocuments(String successMessage) {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            Db.Result documents = Db.executeQuery(documentDef.listSql(false), List.of("%%"));
            List<Item> boardMembers = Db.items(Entities.BOARD);
            return new PageData(documents, boardMembers);
        }, data -> {
            documentModel.setDataVector(data.documents.rows.toArray(new Object[0][]),
                    data.documents.columns.toArray(new Object[0]));
            uploadedBy.removeAllItems();
            for (Item item : data.boardMembers) uploadedBy.addItem(item);
            updateControls();
            if (successMessage != null) {
                feedback.setText(successMessage + " (" + data.documents.rows.size() + " documents).");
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
        documentType.setEnabled(!busy);
        link.setEnabled(!busy);
        academicYear.setEnabled(!busy);
        uploadedBy.setEnabled(!busy);
        addButton.setEnabled(!busy);
        refreshButton.setEnabled(!busy);
        documentTable.setEnabled(!busy);
        updateControls();
    }

    private void updateControls() {
        boolean hasUploader = uploadedBy.getItemCount() > 0;
        boolean hasSelection = documentTable.getSelectedRow() >= 0;
        addButton.setEnabled(!busy && activeWorker == null && hasUploader);
        uploadedBy.setEnabled(!busy && hasUploader);
        deleteButton.setEnabled(!busy && activeWorker == null && hasSelection);
    }

    private void clearForm() {
        title.setText("");
        documentType.setSelectedIndex(0);
        link.setText("");
        academicYear.setText("");
    }

    private void showValidationErrors(Crud.ValidationException exception) {
        StringBuilder message = new StringBuilder("Please correct the following:\n");
        for (String problem : exception.problems) message.append("\n\u2022 ").append(problem);
        feedback.setText("Please correct the document information.");
        JOptionPane.showMessageDialog(this, message.toString(),
                "Document information needs attention", JOptionPane.WARNING_MESSAGE);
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
        final Db.Result documents;
        final List<Item> boardMembers;

        PageData(Db.Result documents, List<Item> boardMembers) {
            this.documents = documents;
            this.boardMembers = boardMembers;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new DocumentManagementFrame().setVisible(true));
    }
}
