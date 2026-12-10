package aisc;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** A GUI for selecting and running the application's seven reports. */
public final class ReportManagementFrame extends JFrame {

    private final List<Report> reports = Reports.all();
    private final DefaultListModel<Report> reportModel = new DefaultListModel<>();
    private final JList<Report> reportList = new JList<>(reportModel);
    private final JLabel reportTitle = new JLabel("Select a report");
    private final JLabel reportTags = new JLabel(" ");
    private final JTextArea reportQuestion = new JTextArea(3, 40);
    private final JPanel parameterPanel = new JPanel(new GridBagLayout());
    private final JButton runButton = new JButton("Run Report");
    private final DefaultTableModel resultModel = new DefaultTableModel() {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable resultTable = new JTable(resultModel);
    private final JPanel resultsBody = new JPanel(new BorderLayout());
    private final JLabel feedback = new JLabel("Connecting to the database...");
    private final List<ParameterInput> parameterInputs = new ArrayList<>();
    private Map<String, List<Item>> lookupOptions = new LinkedHashMap<>();
    private Report selectedReport;
    private SwingWorker<?, ?> activeWorker;
    private boolean connected;
    private boolean busy;

    public ReportManagementFrame() {
        super("AISC Club Manager - Reports");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new java.awt.Dimension(900, 600));
        setSize(1100, 720);
        setLocationRelativeTo(null);

        add(createContent(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
        feedback.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        for (Report report : reports) reportModel.addElement(report);
        reportList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        reportList.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                setText(value instanceof Report ? ((Report) value).title : "");
                return this;
            }
        });
        reportList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) selectReport(reportList.getSelectedValue());
        });
        runButton.addActionListener(event -> runSelectedReport());
        resultTable.setAutoCreateRowSorter(true);
        resultTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent event) {
                Db.cleanup();
            }
        });

        reportList.setEnabled(false);
        runButton.setEnabled(false);
        loadLookupOptions();
    }

    private JPanel createContent() {
        JPanel content = new JPanel(new BorderLayout(12, 12));
        content.setBorder(BorderFactory.createEmptyBorder(16, 16, 8, 16));

        JLabel heading = new JLabel("Reports");
        heading.setFont(heading.getFont().deriveFont(20f));
        content.add(heading, BorderLayout.NORTH);

        JPanel reportDetails = new JPanel(new BorderLayout(8, 8));
        reportDetails.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 4));
        reportTitle.setFont(reportTitle.getFont().deriveFont(17f));
        reportDetails.add(reportTitle, BorderLayout.NORTH);

        JPanel description = new JPanel(new BorderLayout(4, 4));
        description.add(reportTags, BorderLayout.NORTH);
        reportQuestion.setEditable(false);
        reportQuestion.setLineWrap(true);
        reportQuestion.setWrapStyleWord(true);
        reportQuestion.setOpaque(false);
        description.add(reportQuestion, BorderLayout.CENTER);
        reportDetails.add(description, BorderLayout.CENTER);

        parameterPanel.setBorder(BorderFactory.createTitledBorder("Report options"));
        reportDetails.add(parameterPanel, BorderLayout.SOUTH);

        JPanel results = new JPanel(new BorderLayout(8, 8));
        resultsBody.add(new JScrollPane(resultTable), BorderLayout.CENTER);
        results.add(resultsBody, BorderLayout.CENTER);
        JPanel actions = new JPanel(new BorderLayout(8, 0));
        actions.add(runButton, BorderLayout.WEST);
        results.add(actions, BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(reportList), reportDetails);
        split.setResizeWeight(0.28);
        split.setDividerLocation(280);

        JPanel right = new JPanel(new BorderLayout(8, 8));
        right.add(split, BorderLayout.CENTER);
        right.add(results, BorderLayout.SOUTH);
        results.setPreferredSize(new java.awt.Dimension(100, 300));
        content.add(right, BorderLayout.CENTER);
        content.add(ScreenNavigation.createBackFooter(this), BorderLayout.SOUTH);
        return content;
    }

    private void loadLookupOptions() {
        runTask(() -> {
            if (!connected) {
                Db.connect();
                connected = true;
            }
            Map<String, List<Item>> options = new LinkedHashMap<>();
            for (Report report : reports) {
                for (Report.Param param : report.params) {
                    if (param.lookupSql != null && !options.containsKey(param.lookupSql)) {
                        options.put(param.lookupSql, Db.items(param.lookupSql));
                    }
                }
            }
            return options;
        }, options -> {
            lookupOptions = options;
            reportList.setEnabled(true);
            reportList.setSelectedIndex(0);
            feedback.setText("Connected. Choose a report and run it.");
        });
    }

    private void selectReport(Report report) {
        selectedReport = report;
        parameterInputs.clear();
        parameterPanel.removeAll();
        resultModel.setRowCount(0);
        resultModel.setColumnCount(0);
        showTableResults();
        if (report == null) {
            reportTitle.setText("Select a report");
            reportTags.setText(" ");
            reportQuestion.setText("");
            runButton.setEnabled(false);
            return;
        }

        reportTitle.setText(report.title);
        reportTags.setText(report.tags);
        reportQuestion.setText(report.question);
        if (report.params.isEmpty()) {
            parameterPanel.add(new JLabel("This report has no options."));
        } else {
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(5, 5, 5, 5);
            c.anchor = GridBagConstraints.WEST;
            c.fill = GridBagConstraints.HORIZONTAL;
            int row = 0;
            for (Report.Param param : report.params) {
                JComponent input;
                if (param.lookupSql != null) {
                    JComboBox<Item> choices = new JComboBox<>();
                    if (param.optional) choices.addItem(new Item("", "All"));
                    List<Item> options = lookupOptions.getOrDefault(param.lookupSql, List.of());
                    for (Item item : options) choices.addItem(item);
                    input = choices;
                } else {
                    JTextField text = new JTextField(param.defaultText == null ? "" : param.defaultText, 18);
                    input = text;
                }
                c.gridy = row;
                c.gridx = 0;
                c.weightx = 0;
                parameterPanel.add(new JLabel(param.label), c);
                c.gridx = 1;
                c.weightx = 1;
                parameterPanel.add(input, c);
                parameterInputs.add(new ParameterInput(param, input));
                row++;
            }
        }
        parameterPanel.revalidate();
        parameterPanel.repaint();
        updateControls();
    }

    private void runSelectedReport() {
        if (selectedReport == null) return;
        List<Object> values = new ArrayList<>();
        for (ParameterInput parameterInput : parameterInputs) {
            Report.Param param = parameterInput.param;
            if (param.lookupSql != null) {
                Object selection = ((JComboBox<?>) parameterInput.component).getSelectedItem();
                if (!(selection instanceof Item)) {
                    showInputError(param.label + " has no available options.");
                    return;
                }
                Item selected = (Item) selection;
                values.add(selected.id);
            } else {
                String text = ((JTextField) parameterInput.component).getText().trim();
                if (param.integer) {
                    int number;
                    try {
                        number = Integer.parseInt(text);
                    } catch (NumberFormatException exception) {
                        showInputError(param.label + " must be a whole number.");
                        return;
                    }
                    if (number < 1) {
                        showInputError(param.label + " must be at least 1.");
                        return;
                    }
                    values.add(number);
                } else {
                    values.add(text);
                }
            }
        }

        List<Object> bound = new ArrayList<>();
        for (int parameterIndex : selectedReport.bind) {
            if (parameterIndex < 0 || parameterIndex >= values.size()) {
                showInputError("This report has an invalid parameter configuration.");
                return;
            }
            bound.add(values.get(parameterIndex));
        }
        Report report = selectedReport;
        runTask(() -> Db.executeQuery(report.sql, bound), result -> {
            if (report == reports.get(0)) {
                showEventDetails(result);
            } else if (result.rows.isEmpty()) {
                showNoResults(report);
            } else {
                resultModel.setDataVector(result.rows.toArray(new Object[0][]),
                        result.columns.toArray(new Object[0]));
                showTableResults();
            }
            feedback.setText(result.rows.isEmpty()
                    ? "Report complete: no matching rows."
                    : "Report complete: " + result.rows.size() + " row(s).");
        });
    }

    private void showNoResults(Report report) {
        resultModel.setRowCount(0);
        resultModel.setColumnCount(0);
        String message = report == reports.get(3)
                ? "No active members without check-ins were found."
                : "No rows matched this report.";
        resultsBody.removeAll();
        resultsBody.add(new JLabel(message, JLabel.CENTER), BorderLayout.CENTER);
        resultsBody.revalidate();
        resultsBody.repaint();
    }

    private void showTableResults() {
        resultsBody.removeAll();
        resultsBody.add(new JScrollPane(resultTable), BorderLayout.CENTER);
        resultsBody.revalidate();
        resultsBody.repaint();
    }

    private void showEventDetails(Db.Result result) {
        if (result.rows.isEmpty()) {
            resultsBody.removeAll();
            resultsBody.add(new JLabel("No event details were returned. Refresh the event options and try again."),
                    BorderLayout.CENTER);
            resultsBody.revalidate();
            resultsBody.repaint();
            return;
        }

        Object[] firstRow = result.rows.get(0);
        JPanel details = new JPanel(new GridLayout(0, 2, 10, 6));
        details.setBorder(BorderFactory.createTitledBorder("Event details"));
        addEventDetail(details, "Event", result, firstRow, "Event");
        addEventDetail(details, "Starts", result, firstRow, "Starts");
        addEventDetail(details, "Location", result, firstRow, "Location");
        addEventDetail(details, "Run by", result, firstRow, "Run By");
        addEventDetail(details, "Position", result, firstRow, "Runner Position");

        List<Object[]> checkIns = new ArrayList<>();
        for (Object[] row : result.rows) {
            Object attendee = value(result, row, "Attendee");
            if (attendee != null && !attendee.toString().isBlank()) {
                checkIns.add(new Object[]{
                        attendee,
                        value(result, row, "Email"),
                        value(result, row, "Checked In")
                });
            }
        }

        JPanel attendance = new JPanel(new BorderLayout(8, 8));
        attendance.setBorder(BorderFactory.createTitledBorder("Check-ins (" + checkIns.size() + ")"));
        if (checkIns.isEmpty()) {
            attendance.add(new JLabel("No check-ins have been recorded for this event."),
                    BorderLayout.CENTER);
        } else {
            DefaultTableModel attendeesModel = new DefaultTableModel(
                    checkIns.toArray(new Object[0][]),
                    new Object[]{"Attendee", "Email", "Checked In"}) {
                @Override public boolean isCellEditable(int row, int column) { return false; }
            };
            JTable attendeesTable = new JTable(attendeesModel);
            attendeesTable.setAutoCreateRowSorter(true);
            attendance.add(new JScrollPane(attendeesTable), BorderLayout.CENTER);
        }

        JPanel eventView = new JPanel(new BorderLayout(8, 12));
        eventView.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        eventView.add(details, BorderLayout.NORTH);
        eventView.add(attendance, BorderLayout.CENTER);
        resultsBody.removeAll();
        resultsBody.add(new JScrollPane(eventView), BorderLayout.CENTER);
        resultsBody.revalidate();
        resultsBody.repaint();
    }

    private void addEventDetail(JPanel panel, String label, Db.Result result, Object[] row, String column) {
        panel.add(new JLabel(label + ":"));
        Object content = value(result, row, column);
        String text = content == null || content.toString().isBlank()
                ? "Not available" : content.toString();
        panel.add(new JLabel(text));
    }

    private Object value(Db.Result result, Object[] row, String column) {
        int index = result.columns.indexOf(column);
        return index < 0 || index >= row.length ? null : row[index];
    }

    private void updateControls() {
        boolean requiredOptionsAvailable = true;
        for (ParameterInput input : parameterInputs) {
            if (input.param.lookupSql != null && !input.param.optional
                    && ((JComboBox<?>) input.component).getItemCount() == 0) {
                requiredOptionsAvailable = false;
                if (!busy) {
                    feedback.setText("No available options for " + input.param.label + ".");
                }
                break;
            }
        }
        runButton.setEnabled(!busy && activeWorker == null
                && selectedReport != null && requiredOptionsAvailable);
        for (ParameterInput input : parameterInputs) input.component.setEnabled(!busy);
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
        reportList.setEnabled(!busy && !lookupOptions.isEmpty());
        runButton.setEnabled(!busy);
        for (ParameterInput input : parameterInputs) input.component.setEnabled(!busy);
        updateControls();
    }

    private void showInputError(String message) {
        feedback.setText(message);
        JOptionPane.showMessageDialog(this, message, "Check report options",
                JOptionPane.WARNING_MESSAGE);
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
        feedback.setText("The report could not be run.");
        JOptionPane.showMessageDialog(this, message, "Report failed", JOptionPane.ERROR_MESSAGE);
    }

    private static final class ParameterInput {
        final Report.Param param;
        final JComponent component;

        ParameterInput(Report.Param param, JComponent component) {
            this.param = param;
            this.component = component;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ReportManagementFrame().setVisible(true));
    }
}
