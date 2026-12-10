package aisc;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

public final class Crud {

    private Crud() {}

    public static final class ValidationException extends Exception {
        public final List<String> problems;
        ValidationException(List<String> problems) {
            super(String.join("\n", problems));
            this.problems = problems;
        }
    }

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter TS =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm[:ss]").withResolverStyle(ResolverStyle.STRICT);

    // ------------------------------------------------------------ validation

    /*
     * Converts raw user input (Strings, or ids picked from a lookup) to typed
     * values. Blank becomes null. Collects every problem before failing.
     */
    public static Map<String, Object> parse(EntityDef def, Map<String, Object> raw, boolean inserting)
            throws ValidationException {
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (Field f : def.fields) {
            Object v = raw.get(f.column);
            if (v instanceof String) {
                v = ((String) v).trim();
                if (((String) v).isEmpty()) v = null;
            }
            if (f.autoId) {
                if (v != null) out.put(f.column, Integer.valueOf(v.toString()));
                continue;
            }
            if (v == null) {
                if (f.required && !(inserting && f.hasDefault)) problems.add(f.label + " is required.");
                out.put(f.column, null);
                continue;
            }
            try {
                switch (f.kind) {
                    case INT:
                        v = Integer.valueOf(v.toString());
                        break;
                    case DATE:
                        v = LocalDate.parse(v.toString(), DATE);
                        break;
                    case TIMESTAMP:
                        v = LocalDateTime.parse(v.toString(), TS);
                        break;
                    default:
                        break;
                }
            } catch (NumberFormatException ex) {
                problems.add(f.label + " must be a whole number.");
                continue;
            } catch (DateTimeParseException ex) {
                problems.add(f.label + " must be a valid " + (f.kind == Field.Kind.DATE
                        ? "date like 2026-12-10." : "date and time like 2026-12-10 18:30."));
                continue;
            }
            if (v instanceof String) {
                String s = (String) v;
                if (f.maxLength > 0 && s.length() > f.maxLength) {
                    problems.add(f.label + " can be at most " + f.maxLength + " characters.");
                    continue;
                }
                if (f.pattern != null && !s.matches(f.pattern)) {
                    problems.add(f.label + ": " + f.patternHint);
                    continue;
                }
            }
            out.put(f.column, v);
        }
        if (!problems.isEmpty()) throw new ValidationException(problems);
        return out;
    }

    // ------------------------------------------------------------ SQL

    /** INSERT ... RETURNING the key columns. Blank defaulted columns are left out. */
    public static Map<String, Object> insert(EntityDef def, Map<String, Object> vals) throws SQLException {
        StringJoiner cols = new StringJoiner(", "), marks = new StringJoiner(", ");
        List<Object> params = new ArrayList<>();
        for (Field f : def.fields) {
            Object v = vals.get(f.column);
            if (v == null && (f.autoId || f.hasDefault || !f.required)) continue;
            cols.add(f.column);
            marks.add("?");
            params.add(v);
        }
        StringJoiner keys = new StringJoiner(", ");
        for (Field k : def.keyFields()) keys.add(k.column);
        String sql = "INSERT INTO " + def.table + " (" + cols + ") VALUES (" + marks + ") RETURNING " + keys;
        try (PreparedStatement ps = Db.prepare(sql, params.toArray()); ResultSet rs = ps.executeQuery()) {
            Map<String, Object> key = new LinkedHashMap<>();
            if (rs.next()) for (Field k : def.keyFields()) key.put(k.column, rs.getObject(k.column));
            return key;
        }
    }

    /** Loads one row by key as display strings / ids, ready to show or edit. */
    public static Map<String, Object> load(EntityDef def, Map<String, Object> key) throws SQLException {
        StringJoiner cols = new StringJoiner(", ");
        for (Field f : def.fields) cols.add(f.column);
        List<Object> params = new ArrayList<>();
        String sql = "SELECT " + cols + " FROM " + def.table + " WHERE " + where(def, key, params);
        try (PreparedStatement ps = Db.prepare(sql, params.toArray()); ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            Map<String, Object> row = new LinkedHashMap<>();
            for (Field f : def.fields) {
                Object v;
                switch (f.kind) {
                    case DATE: {
                        LocalDate d = rs.getObject(f.column, LocalDate.class);
                        v = d == null ? "" : d.toString();
                        break;
                    }
                    case TIMESTAMP: {
                        LocalDateTime t = rs.getObject(f.column, LocalDateTime.class);
                        v = t == null ? "" : t.format(t.getSecond() == 0 ? Db.TS : TS_OUT);
                        break;
                    }
                    case LOOKUP:
                        v = rs.getObject(f.column);
                        break;
                    default: {
                        Object o = rs.getObject(f.column);
                        v = o == null ? "" : o.toString();
                    }
                }
                row.put(f.column, v);
            }
            return row;
        }
    }
    private static final DateTimeFormatter TS_OUT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** UPDATE every non-key column of the row identified by key. */
    public static int update(EntityDef def, Map<String, Object> key, Map<String, Object> vals) throws SQLException {
        StringJoiner set = new StringJoiner(", ");
        List<Object> params = new ArrayList<>();
        for (Field f : def.fields) {
            if (f.key) continue;
            set.add(f.column + " = ?");
            params.add(vals.get(f.column));
        }
        if (params.isEmpty()) return 0;
        String sql = "UPDATE " + def.table + " SET " + set + " WHERE " + where(def, key, params);
        return Db.update(sql, params.toArray());
    }

    public static int delete(EntityDef def, Map<String, Object> key) throws SQLException {
        List<Object> params = new ArrayList<>();
        String sql = "DELETE FROM " + def.table + " WHERE " + where(def, key, params);
        return Db.update(sql, params.toArray());
    }

    private static String where(EntityDef def, Map<String, Object> key, List<Object> params) {
        StringJoiner w = new StringJoiner(" AND ");
        for (Field k : def.keyFields()) {
            w.add(k.column + " = ?");
            params.add(key.get(k.column));
        }
        return w.toString();
    }
}
