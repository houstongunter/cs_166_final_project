package aisc;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Db {

    private static Connection conn;

    private Db() {}

    public static void connect() throws SQLException {
        String host = setting("PGHOST", "localhost");
        String port = setting("PGPORT", "5432");
        String database = setting("PGDATABASE", "aisc");
        String user = setting("PGUSER", System.getProperty("user.name", "postgres"));
        String password = setting("PGPASSWORD", "");
        String url = "jdbc:postgresql://" + host + ":" + port + "/" + database;
        conn = DriverManager.getConnection(url, user, password);
    }

    private static String setting(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    // Returns the connection or reports that no connection is open
    public static Connection get() throws SQLException {
        if (conn == null) {
            throw new SQLException("Not connected to the database", "08003");
        }
        return conn;
    }

    public static void cleanup() {
        try {
            if (conn != null) conn.close();
        } catch (SQLException e) {
            // do nothing
        }
    }

    // Use parameterized SQL statements, such as PreparedStatement in JDBC, for queries involving user input.
    // Do not construct SQL statements by concatenating untrusted input.
    public static PreparedStatement prepare(String sql, Object... params) throws SQLException {
        PreparedStatement ps = get().prepareStatement(sql);
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
        return ps;
    }

    public static int update(String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = prepare(sql, params)) {
            return ps.executeUpdate();
        }
    }

    public static final class Result {
        public final List<String> columns = new ArrayList<>();
        public final List<Object[]> rows = new ArrayList<>();
    }

    public static Result executeQuery(String sql, List<Object> params) throws SQLException {
        try (PreparedStatement ps = prepare(sql, params.toArray()); ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData rsmd = rs.getMetaData();
            int numCol = rsmd.getColumnCount();
            Result res = new Result();
            for (int i = 1; i <= numCol; i++) {
                res.columns.add(pretty(rsmd.getColumnLabel(i)));
            }
            while (rs.next()) {
                Object[] r = new Object[numCol];
                for (int i = 1; i <= numCol; i++) {
                    Object v = rs.getObject(i); // rs is 1-indexed
                    if (v instanceof Timestamp) {
                        v = TS.format(((Timestamp) v).toLocalDateTime());
                    }
                    else if (v != null && !(v instanceof Number)) { 
                        v = v.toString();
                    }
                    r[i-1] = v; // r is 0 indexed
                }
                res.rows.add(r);
            }
            return res;
        }
    }

    // col 1 should be an ID, col 2 should be the display label
    // lets GUI show the display label instead of an arbitrary ID
    public static List<Item> items(String sql) throws SQLException {
        List<Item> out = new ArrayList<>();
        try (PreparedStatement ps = prepare(sql); ResultSet rs = ps.executeQuery()) {
            boolean two = rs.getMetaData().getColumnCount() > 1;
            while (rs.next()) {
                out.add(new Item(rs.getObject(1), two ? rs.getString(2) : rs.getString(1)));
            }
        }
        return out;
    }

    public static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** member_id -> Member Id */
    public static String pretty(String col) {
        String[] parts = col.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    private static final Map<String, String> CONSTRAINT_MSG = new HashMap<>();
    private static final Map<String, String> TABLE_NAME = new HashMap<>();
    static {
        CONSTRAINT_MSG.put("member_email_uk", "Another member already uses this email address (emails are unique, ignoring case).");
        CONSTRAINT_MSG.put("member_email_format_ck", "The email address is not valid (expected name@domain.edu).");
        CONSTRAINT_MSG.put("member_status_ck", "Status must be Active, Inactive or Alumni.");
        CONSTRAINT_MSG.put("member_grad_date_ck", "Graduation date must be between 2000-01-01 and 2040-12-31.");
        CONSTRAINT_MSG.put("member_first_name_ck", "First name cannot be blank.");
        CONSTRAINT_MSG.put("member_last_name_ck", "Last name cannot be blank.");
        CONSTRAINT_MSG.put("board_member_pk", "This member already has a board record. Edit the existing one instead.");
        CONSTRAINT_MSG.put("board_member_term_ck", "Term end must be on or after term start.");
        CONSTRAINT_MSG.put("president_only_one_uk", "The club already has a President. Use \"Make President\" to hand the role over.");
        CONSTRAINT_MSG.put("project_manager_pk", "This member is already a project manager.");
        CONSTRAINT_MSG.put("branch_name_uk", "A branch with this name already exists.");
        CONSTRAINT_MSG.put("branch_lead_uk", "That board member already leads another branch (a board member leads at most one).");
        CONSTRAINT_MSG.put("event_title_start_uk", "An event with the same title and start time already exists.");
        CONSTRAINT_MSG.put("event_time_ck", "The event must end after it starts.");
        CONSTRAINT_MSG.put("event_term_ck", "Academic term must look like \"Fall 2026\" (Fall, Winter, Spring or Summer + year).");
        CONSTRAINT_MSG.put("event_type_ck", "Unknown event type.");
        CONSTRAINT_MSG.put("attends_pk", "This member is already checked in to this event.");
        CONSTRAINT_MSG.put("belongs_to_pk", "This member is already on that branch's team.");
        CONSTRAINT_MSG.put("participates_in_pk", "This member already participates in that project.");
        CONSTRAINT_MSG.put("project_cycle_title_term_uk", "A project with this title already exists in that term.");
        CONSTRAINT_MSG.put("project_cycle_dates_ck", "Project end date must be on or after its start date.");
        CONSTRAINT_MSG.put("project_cycle_max_ck", "Max members must be greater than 0.");
        CONSTRAINT_MSG.put("project_cycle_term_ck", "Academic term must look like \"Fall 2026\".");
        CONSTRAINT_MSG.put("document_link_uk", "Another document already uses this link.");
        CONSTRAINT_MSG.put("document_link_ck", "The link must start with http:// or https://.");
        CONSTRAINT_MSG.put("document_year_ck", "Academic year must look like 2026-2027 (two consecutive years).");
        CONSTRAINT_MSG.put("task_priority_ck", "Priority must be Low, Medium or High.");
        CONSTRAINT_MSG.put("task_status_ck", "Status must be To Do, In Progress or Done.");

        TABLE_NAME.put("member", "member");
        TABLE_NAME.put("board_member", "board member");
        TABLE_NAME.put("president", "President");
        TABLE_NAME.put("project_manager", "project manager");
        TABLE_NAME.put("branch", "branch");
        TABLE_NAME.put("event", "event");
        TABLE_NAME.put("attends", "attendance (check-in)");
        TABLE_NAME.put("belongs_to", "branch team membership");
        TABLE_NAME.put("project_cycle", "project cycle");
        TABLE_NAME.put("participates_in", "project participation");
        TABLE_NAME.put("task", "task");
        TABLE_NAME.put("document", "document");
    }

    // Turns a SQLException into a sentence for the user.
    public static String friendly(SQLException e) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        ServerErrorMessage sem = (e instanceof PSQLException) ? ((PSQLException) e).getServerErrorMessage() : null;
        String constraint = sem == null ? null : sem.getConstraint();
        String detail = sem == null ? null : sem.getDetail();
        String table = sem == null ? null : sem.getTable();
        String column = sem == null ? null : sem.getColumn();

        if (constraint != null && CONSTRAINT_MSG.containsKey(constraint)) {
            return CONSTRAINT_MSG.get(constraint);
        }
        switch (state) {
            case "23505":
                return "Duplicate record: " + (detail != null ? detail : e.getMessage());
            case "23503": {
                // Two cases: deleting a parent that is still referenced, or pointing at a missing parent.
                if (detail != null && detail.contains("is still referenced from table")) {
                    String child = detail.replaceAll(".*referenced from table \"([a-z_]+)\".*", "$1");
                    return "This record cannot be deleted or changed because " + TABLE_NAME.getOrDefault(child, child)
                            + " records still refer to it. Remove or reassign those first.";
                }
                if (detail != null && detail.contains("is not present in table")) {
                    String parent = detail.replaceAll(".*not present in table \"([a-z_]+)\".*", "$1");
                    return "The selected " + TABLE_NAME.getOrDefault(parent, parent)
                            + " does not exist (it may have been deleted). Refresh and pick another.";
                }
                return "Foreign key violation: " + e.getMessage();
            }
            case "23502":
                return "\"" + pretty(column == null ? "value" : column) + "\" is required.";
            case "23514":
                return "The value breaks a rule on " + TABLE_NAME.getOrDefault(table, String.valueOf(table))
                        + " (" + constraint + ").";
            case "P0001": // RAISE EXCEPTION in one of the business-rule triggers
                return "Business rule: " + (sem != null ? sem.getMessage() : e.getMessage());
            case "22001":
                return "A value is too long for its field.";
            case "22007": case "22008":
                return "A date or time value is not valid.";
            case "40001": case "40P01":
                return "Another user changed the same data at the same time. Please try again.";
            default:
                if (state.startsWith("08")) {
                    return "Cannot reach the database server. Check that PostgreSQL is running and the connection settings are right.";
                }
                if (state.equals("28P01") || state.equals("28000")) {
                    return "The database rejected the user name or password.";
                }
                if (state.equals("3D000")) {
                    return "That database does not exist. Create it and run setup_db.sh first.";
                }
                return e.getMessage();
        }
    }
}
