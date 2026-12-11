package aisc;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
runs automated checks with run.sh --selftest: 
lists and reports run, validation catches bad input, insert/load/update/delete work, 
SQL-injection text is stored as plain data, constraints and triggers fire, 
and the presidency transaction commits and rolls back correctly
 */
public final class SelfTest {

    private SelfTest() {}

    private static int pass, fail;

    interface Work { void run() throws Exception; }

    public static boolean run() throws Exception {
        Db.connect();
        Connection c = Db.get();
        c.setAutoCommit(false);
        try {
            listsAndReports();
            validation();
            crud();
            integrity();
            transactions();
        } finally {
            c.rollback();
            c.setAutoCommit(true);
            Db.cleanup();
        }
        System.out.printf("%n%d passed, %d failed (all changes rolled back)%n", pass, fail);
        return fail == 0;
    }

    // ------------------------------------------------------------ helpers

    private static void check(String name, Work w) {
        Savepoint sp = null;
        try {
            sp = Db.get().setSavepoint();
            w.run();
            Db.get().releaseSavepoint(sp);
            ok(name, "");
        } catch (Throwable t) {
            rollbackTo(sp);
            bad(name, t.toString());
        }
    }

    /** Runs w and expects an SQLException with the given SQLState. */
    private static void expectError(String name, String state, Work w) {
        Savepoint sp = null;
        try {
            sp = Db.get().setSavepoint();
            w.run();
            rollbackTo(sp);
            bad(name, "expected error " + state + " but the statement succeeded");
        } catch (SQLException e) {
            rollbackTo(sp);
            if (state.equals(e.getSQLState())) ok(name, "-> " + Db.friendly(e));
            else bad(name, "expected " + state + " got " + e.getSQLState() + ": " + e.getMessage());
        } catch (Throwable t) {
            rollbackTo(sp);
            bad(name, t.toString());
        }
    }

    private static void rollbackTo(Savepoint sp) {
        try { if (sp != null) Db.get().rollback(sp); } catch (SQLException ignored) { }
    }

    private static void ok(String name, String extra) {
        pass++;
        System.out.println("  PASS  " + name + (extra.isEmpty() ? "" : "  " + extra));
    }

    private static void bad(String name, String why) {
        fail++;
        System.out.println("  FAIL  " + name + "  " + why);
    }

    private static void assertTrue(boolean b, String msg) throws Exception {
        if (!b) throw new Exception(msg);
    }

    private static EntityDef def(String table) {
        for (EntityDef d : Entities.all()) if (d.table.equals(table)) return d;
        throw new IllegalArgumentException(table);
    }

    private static Map<String, Object> raw(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static Object first(String sql, Object... params) throws SQLException {
        Db.Result result = Db.executeQuery(sql, java.util.Arrays.asList(params));
        return result.rows.isEmpty() ? null : result.rows.get(0)[0];
    }

    // ------------------------------------------------------------ tests

    private static void listsAndReports() {
        System.out.println("\nTable search queries");
        for (EntityDef d : Entities.all()) {
            check(d.title + ": list + search", () -> {
                int all = Db.executeQuery(d.listSql(false), List.of("%%")).rows.size();
                int some = Db.executeQuery(d.listSql(false), List.of("%a%")).rows.size();
                assertTrue(all > 0, "no rows");
                assertTrue(some <= all, "search returned more rows than list");
                if (d.filterExpr != null) Db.executeQuery(d.listSql(true), List.of("%%", d.filterChoices[0]));
                for (Field f : d.fields) if (f.lookupSql != null) Db.items(f.lookupSql);
                System.out.print("        " + all + " rows; ");
            });
        }
        System.out.println("\nReports (first choice for each parameter)");
        for (Report r : Reports.all()) {
            check(r.title, () -> {
                List<Object> vals = new ArrayList<>();
                for (Report.Param p : r.params) {
                    if (p.lookupSql != null) {
                        if (p.optional) vals.add("");
                        else vals.add(Db.items(p.lookupSql).get(0).id);
                    } else vals.add(p.integer ? (Object) Integer.parseInt(p.defaultText) : p.defaultText);
                }
                List<Object> bound = new ArrayList<>();
                for (int i : r.bind) bound.add(vals.get(i));
                int n = Db.executeQuery(r.sql, bound).rows.size();
                assertTrue(n > 0, "returned no rows with sample data");
                System.out.print("        " + n + " rows; ");
            });
        }
    }

    private static void validation() {
        System.out.println("\nClient-side validation (before any SQL is sent)");
        EntityDef m = def("member");
        check("bad email, date and missing name are all reported", () -> {
            try {
                Crud.parse(m, raw("first_name", "  ", "last_name", "Lee", "email", "not-an-email",
                        "graduation_date", "2026-02-30", "status", "Active"), true);
                throw new Exception("no ValidationException");
            } catch (Crud.ValidationException ve) {
                assertTrue(ve.problems.size() == 3, "expected 3 problems, got " + ve.problems);
            }
        });
        check("blank join date / status allowed on insert (DB default)", () ->
                Crud.parse(m, raw("first_name", "A", "last_name", "B", "email", "a@b.edu"), true));
        check("non-numeric max members rejected", () -> {
            try {
                Crud.parse(def("project_cycle"), raw("title", "X", "academic_term", "Fall 2026",
                        "start_date", "2026-09-01", "end_date", "2026-12-01", "max_members", "ten",
                        "status", "Planned", "manager_id", 1), true);
                throw new Exception("accepted");
            } catch (Crud.ValidationException ok) { /* expected */ }
        });
        check("SQL injection text is stored as plain data", () -> {
            String evil = "x'); DROP TABLE member; --";
            Map<String, Object> key = Crud.insert(m, Crud.parse(m, raw("first_name", evil, "last_name", "T",
                    "email", "inject.test@ucr.edu", "status", "Active"), true));
            Object back = first("SELECT first_name FROM member WHERE member_id = ?", key.get("member_id"));
            assertTrue(evil.equals(back), "value changed");
            assertTrue(first("SELECT count(*) FROM member") != null, "member table gone");
        });
    }

    private static void crud() {
        System.out.println("\nInsert / search / update / delete");
        EntityDef m = def("member");
        check("member: insert -> load -> update -> delete", () -> {
            Map<String, Object> key = Crud.insert(m, Crud.parse(m, raw("first_name", "Test", "last_name",
                    "Student", "email", "Test.Student@UCR.edu", "major", "CS", "status", "Active"), true));
            Map<String, Object> row = Crud.load(m, key);
            assertTrue("Test".equals(row.get("first_name")), "load");
            assertTrue(!row.get("join_date").toString().isEmpty(), "join_date default not applied");
            int found = Db.executeQuery(m.listSql(false), List.of("%test.student%")).rows.size();
            assertTrue(found == 1, "search found " + found);
            Map<String, Object> raw = new LinkedHashMap<>(row);
            raw.put("major", "Data Science");
            assertTrue(Crud.update(m, key, Crud.parse(m, raw, false)) == 1, "update");
            assertTrue("Data Science".equals(Crud.load(m, key).get("major")), "update not saved");
            assertTrue(Crud.delete(m, key) == 1, "delete");
            assertTrue(Crud.load(m, key) == null, "still there");
        });
        check("event + check-in + participant (relationship tables)", () -> {
            Object runner = first("SELECT member_id FROM current_board WHERE NOT is_president LIMIT 1");
            Object member = first("SELECT member_id FROM member WHERE status = 'Active' ORDER BY member_id LIMIT 1");
            EntityDef e = def("event");
            Map<String, Object> ek = Crud.insert(e, Crud.parse(e, raw("title", "SelfTest Meeting",
                    "event_type", "General Meeting", "academic_term", "Fall 2026", "location", "WCH 205",
                    "start_time", "2026-12-01 18:00", "end_time", "2026-12-01 19:30", "runner_id", runner), true));
            EntityDef a = def("attends");
            Crud.insert(a, Crud.parse(a, raw("member_id", member, "event_id", ek.get("event_id"),
                    "check_in_time", "2026-12-01 18:05"), true));
            assertTrue(Db.executeQuery(def("attends").listSql(false), List.of("%SelfTest Meeting%")).rows.size() == 1,
                    "check-in not visible in search");
        });
    }

    private static void integrity() {
        System.out.println("\nIntegrity: the database refuses bad data, the app explains why");
        EntityDef m = def("member");
        expectError("duplicate email (case-insensitive)", "23505", () -> {
            String email = (String) first("SELECT upper(email) FROM member LIMIT 1");
            Crud.insert(m, Crud.parse(m, raw("first_name", "Dup", "last_name", "Licate", "email", email), true));
        });
        expectError("delete a member who has attendance history", "23503", () -> {
            Object id = first("SELECT member_id FROM attends a WHERE NOT EXISTS "
                    + "(SELECT 1 FROM board_member b WHERE b.member_id = a.member_id) LIMIT 1");
            Crud.delete(m, Map.of("member_id", id));
        });
        expectError("delete a board member who ran events", "23503", () -> {
            Object id = first("SELECT runner_id FROM event e WHERE NOT EXISTS "
                    + "(SELECT 1 FROM president p WHERE p.member_id = e.runner_id) LIMIT 1");
            Crud.delete(def("board_member"), Map.of("member_id", id));
        });
        expectError("document uploaded by a nonexistent board member", "23503", () -> {
            EntityDef d = def("document");
            Crud.insert(d, Crud.parse(d, raw("title", "Ghost doc", "document_type", "Other",
                    "link", "https://example.org/ghost", "academic_year", "2026-2027", "uploaded_by", 999999), true));
        });
        expectError("event that ends before it starts", "23514", () -> {
            Object runner = first("SELECT member_id FROM current_board LIMIT 1");
            EntityDef e = def("event");
            Crud.insert(e, Crud.parse(e, raw("title", "Backwards", "event_type", "Social", "academic_term",
                    "Fall 2026", "location", "HUB", "start_time", "2026-10-01 18:00",
                    "end_time", "2026-10-01 17:00", "runner_id", runner), true));
        });
        expectError("Alumni member checking in (trigger R7)", "P0001", () -> {
            Object alum = first("SELECT member_id FROM member WHERE status = 'Alumni' LIMIT 1");
            Object ev = first("SELECT event_id FROM event WHERE end_time < LOCALTIMESTAMP ORDER BY start_time DESC LIMIT 1");
            Object t = first("SELECT start_time + interval '5 minutes' FROM event WHERE event_id = " + ev);
            Db.update("INSERT INTO attends (member_id, event_id, check_in_time) VALUES (?, ?, ?)", alum, ev, t);
        });
        expectError("joining a full project (trigger R9)", "P0001", () -> {
            Object full = first("SELECT pc.project_id FROM project_cycle pc JOIN participates_in pi USING (project_id) "
                    + "WHERE pc.status IN ('Planned','Active') GROUP BY pc.project_id "
                    + "HAVING count(*) >= max(pc.max_members) LIMIT 1");
            Object mem = first("SELECT member_id FROM member WHERE status = 'Active' AND member_id NOT IN "
                    + "(SELECT member_id FROM participates_in WHERE project_id = " + full + ") LIMIT 1");
            Crud.insert(def("participates_in"), raw("member_id", mem, "project_id", full));
        });
        expectError("second President row (unique index)", "23505", () -> {
            Object other = first("SELECT member_id FROM current_board WHERE NOT is_president AND branch_led IS NULL "
                    + "AND member_id NOT IN (SELECT member_id FROM project_manager) LIMIT 1");
            Db.update("UPDATE board_member SET position_title = 'President' WHERE member_id = ?", other);
            Db.update("INSERT INTO president (member_id) VALUES (?)", other);
        });
        expectError("removing the only President (deferred trigger R2)", "P0001", () -> {
            Db.update("DELETE FROM president");
            Db.update("SET CONSTRAINTS ALL IMMEDIATE");
        });
        expectError("document year that is not two consecutive years", "23514", () -> {
            Object up = first("SELECT member_id FROM board_member LIMIT 1");
            Db.update("INSERT INTO document (title, document_type, link, academic_year, uploaded_by) "
                    + "VALUES ('Bad', 'Other', 'https://x.org/bad', '2026-2028', ?)", up);
        });
    }

    private static void transactions() {
        System.out.println("\nTransactions");
        check("presidential handover commits all three steps", () -> {
            Object oldId = first("SELECT member_id FROM president");
            Object newId = first("SELECT member_id FROM current_board WHERE NOT is_president AND branch_led IS NULL "
                    + "AND member_id NOT IN (SELECT member_id FROM project_manager) LIMIT 1");
            Entities.handover(newId, oldId, "Past President");
            assertTrue(newId.equals(first("SELECT member_id FROM president")), "president not moved");
            assertTrue("Past President".equals(first(
                    "SELECT position_title FROM board_member WHERE member_id = ?", oldId)), "old title");
        });
        expectError("handover to a branch lead is refused and rolled back", "P0001", () -> {
            Object oldId = first("SELECT member_id FROM president");
            Object lead = first("SELECT lead_id FROM branch WHERE lead_id NOT IN "
                    + "(SELECT member_id FROM project_manager) LIMIT 1");
            Entities.handover(lead, oldId, "Past President");
        });
        check("... and after that rollback the old President is unchanged", () ->
                assertTrue(first("SELECT count(*) FROM president").toString().equals("1"), "president count"));
    }
}
