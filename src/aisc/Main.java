package aisc;

import javax.swing.SwingUtilities;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GUI application entry point.
 *   java -cp "bin:lib/*" aisc.Main              GUI home screen
 *   java -cp "bin:lib/*" aisc.Main --cli        text menu
 *   java -cp "bin:lib/*" aisc.Main --selftest   automated checks
 */
public final class Main {

    private static final BufferedReader in = new BufferedReader(new InputStreamReader(System.in));

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--selftest")) {
            System.exit(SelfTest.run() ? 0 : 1);
            return;
        }
        if (args.length == 0 || !args[0].equals("--cli")) {
            SwingUtilities.invokeLater(() -> new HomeFrame().setVisible(true));
            return;
        }
        if (!connect()) return;
        List<EntityDef> defs = Entities.all();
        while (true) {
            System.out.println("\n=== AISC Club Manager ===");
            System.out.println(" 1) Manage a table (search / add / update / delete)");
            System.out.println(" 2) Run a report");
            System.out.println(" 3) Hand over the presidency");
            System.out.println(" 0) Quit");
            String c = ask("Choice");
            if (c == null || c.equals("0")) break;
            switch (c) {
                case "1": {
                    for (int i = 0; i < defs.size(); i++) System.out.printf(" %2d) %s%n", i + 1, defs.get(i).title);
                    Integer t = pick(defs.size());
                    if (t != null) manage(defs.get(t));
                    break;
                }
                case "2": reports(); break;
                case "3": handover(); break;
                default: System.out.println("Unknown choice.");
            }
        }
        Db.cleanup();
        System.out.println("Bye.");
    }

    // ------------------------------------------------------------ connection

    private static boolean connect() {
        try {
            Db.connect();
            return true;
        } catch (SQLException e) {
            System.out.println("Could not connect: " + Db.friendly(e));
            System.out.println("Check PostgreSQL and the PGHOST, PGPORT, PGDATABASE, PGUSER, and PGPASSWORD settings.");
            return false;
        }
    }

    // ------------------------------------------------------------ one table

    private static void manage(EntityDef def) throws IOException {
        while (true) {
            System.out.println("\n--- " + def.title + " ---  " + def.description);
            System.out.println(" s) Search   a) Add   u) Update   d) Delete   b) Back");
            String c = ask("Choice");
            if (c == null || c.equalsIgnoreCase("b")) return;
            try {
                switch (c.toLowerCase()) {
                    case "s": search(def); break;
                    case "a": add(def); break;
                    case "u": update(def); break;
                    case "d": delete(def); break;
                    default: System.out.println("Unknown choice.");
                }
            } catch (Crud.ValidationException ve) {
                System.out.println("Please fix:");
                for (String p : ve.problems) System.out.println("  - " + p);
            } catch (SQLException se) {
                System.out.println("ERROR: " + Db.friendly(se) + "  (SQLSTATE " + se.getSQLState() + ")");
            } catch (Exception ex) {
                System.out.println("ERROR: " + ex.getMessage());
            }
        }
    }

    private static void search(EntityDef def) throws Exception {
        String text = askDefault("Search text (" + def.searchHint + ")", "");
        List<Object> params = new ArrayList<>();
        params.add("%" + text + "%");
        boolean useFilter = false;
        if (def.filterExpr != null) {
            String f = askDefault(def.filterLabel + " " + String.join("/", def.filterChoices) + " (blank = all)", "");
            if (!f.isEmpty()) {
                params.add(f);
                useFilter = true;
            }
        }
        print(Db.executeQuery(def.listSql(useFilter), params), 50);
    }

    private static void add(EntityDef def) throws Exception {
        Map<String, Object> raw = new LinkedHashMap<>();
        for (Field f : def.fields) {
            if (f.autoId) continue;
            raw.put(f.column, readField(f, ""));
        }
        Map<String, Object> key = Crud.insert(def, Crud.parse(def, raw, true));
        System.out.println("Added " + key);
    }

    private static void update(EntityDef def) throws Exception {
        Map<String, Object> key = readKey(def);
        Map<String, Object> row = Crud.load(def, key);
        if (row == null) {
            System.out.println("No record with " + key);
            return;
        }
        if (!def.hasEditableNonKey()) {
            System.out.println("This table has only key columns; delete and re-add instead.");
            return;
        }
        System.out.println("Press Enter to keep the current value, or type - to clear it.");
        Map<String, Object> raw = new LinkedHashMap<>(row);
        for (Field f : def.fields) {
            if (f.key) continue;
            Object cur = row.get(f.column);
            raw.put(f.column, readField(f, cur == null ? "" : cur.toString()));
        }
        int n = Crud.update(def, key, Crud.parse(def, raw, false));
        System.out.println(n == 1 ? "Saved." : "Nothing updated (record not found).");
    }

    private static void delete(EntityDef def) throws Exception {
        Map<String, Object> key = readKey(def);
        String ok = ask("Delete " + key + "? This cannot be undone. (y/n)");
        if (ok == null || !ok.equalsIgnoreCase("y")) return;
        int n = Crud.delete(def, key);
        System.out.println(n == 1 ? "Deleted." : "Nothing deleted (record not found).");
    }

    private static Map<String, Object> readKey(EntityDef def) throws Exception {
        Map<String, Object> key = new LinkedHashMap<>();
        for (Field k : def.keyFields()) {
            String v = ask(k.label + " (ID)" + (k.lookupSql != null ? ", ? to list" : ""));
            while ("?".equals(v) && k.lookupSql != null) {
                listChoices(k.lookupSql);
                v = ask(k.label + " (ID)");
            }
            try {
                key.put(k.column, Integer.valueOf(v == null ? "" : v.trim()));
            } catch (NumberFormatException e) {
                throw new Exception(k.label + " must be a number.");
            }
        }
        return key;
    }

    /** Prompts for one field. Lookups take an ID; "?" lists the options. */
    private static Object readField(Field f, String current) throws Exception {
        String label = f.label + (f.required && !f.hasDefault ? " *" : "");
        if (f.kind == Field.Kind.CHOICE) label += " [" + String.join("/", f.choices) + "]";
        else if (f.kind == Field.Kind.LOOKUP) label += " (ID, ? to list)";
        else if (f.hint != null) label += " (" + f.hint + ")";
        while (true) {
            String v = askDefault(label, current);
            if (v.equals("-")) return "";
            if (v.equals("?") && f.kind == Field.Kind.LOOKUP) {
                listChoices(f.lookupSql);
                continue;
            }
            if (f.kind == Field.Kind.LOOKUP) {
                if (v.isEmpty()) return null;
                try {
                    return Integer.valueOf(v);
                } catch (NumberFormatException e) {
                    System.out.println("  Enter a numeric ID, or ? to list the options.");
                    continue;
                }
            }
            if (f.kind == Field.Kind.CHOICE && !v.isEmpty()) {
                String match = null;
                for (String ch : f.choices) if (ch.equalsIgnoreCase(v)) match = ch;
                if (match == null) {
                    System.out.println("  Choose one of: " + String.join(", ", f.choices));
                    continue;
                }
                return match;
            }
            return v;
        }
    }

    private static void listChoices(String sql) throws SQLException {
        for (Item it : Db.items(sql)) System.out.printf("  %6s  %s%n", it.id, it.label);
    }

    // ------------------------------------------------------------ reports

    private static void reports() throws IOException {
        List<Report> all = Reports.all();
        System.out.println();
        for (int i = 0; i < all.size(); i++) System.out.println(" " + all.get(i).title + "   [" + all.get(i).tags + "]");
        Integer r = pick(all.size());
        if (r == null) return;
        Report rep = all.get(r);
        System.out.println(rep.question);
        try {
            List<Object> values = new ArrayList<>();
            for (Report.Param p : rep.params) {
                if (p.lookupSql != null) {
                    List<Item> items = Db.items(p.lookupSql);
                    for (int i = 0; i < items.size(); i++) System.out.printf("  %3d) %s%n", i + 1, items.get(i).label);
                    String v = askDefault(p.label + (p.optional ? " (number, blank = all)" : " (number)"),
                            p.optional ? "" : "1");
                    if (v.isEmpty()) {
                        values.add("");
                    } else {
                        int idx = Integer.parseInt(v) - 1;
                        if (idx < 0 || idx >= items.size()) throw new Exception("No option " + v);
                        values.add(items.get(idx).id);
                    }
                } else {
                    String v = askDefault(p.label, p.defaultText);
                    values.add(p.integer ? (Object) Integer.parseInt(v) : v);
                }
            }
            List<Object> bound = new ArrayList<>();
            for (int i : rep.bind) bound.add(values.get(i));
            print(Db.executeQuery(rep.sql, bound), 100);
        } catch (NumberFormatException e) {
            System.out.println("ERROR: please enter a number.");
        } catch (SQLException e) {
            System.out.println("ERROR: " + Db.friendly(e));
        } catch (Exception e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------ presidency

    private static void handover() throws IOException {
        try {
            Db.Result currentPresident = Db.executeQuery(
                    "SELECT first_name || ' ' || last_name FROM president JOIN member USING (member_id)",
                    List.of());
            Object name = currentPresident.rows.isEmpty() ? null : currentPresident.rows.get(0)[0];
            System.out.println("Current President: " + name);
            String id = ask("Member ID of the new President (? to list board members)");
            while ("?".equals(id)) {
                listChoices(Entities.BOARD);
                id = ask("Member ID of the new President");
            }
            String title = askDefault("New title for the outgoing President", "Past President");
            Entities.makePresident(Integer.valueOf(id == null ? "" : id.trim()), title);
            System.out.println("Done: presidency handed over (transaction committed).");
        } catch (NumberFormatException e) {
            System.out.println("ERROR: the member ID must be a number.");
        } catch (SQLException e) {
            System.out.println("ERROR: " + Db.friendly(e) + "  (rolled back, nothing changed)");
        } catch (Exception e) {
            System.out.println("ERROR: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------ console helpers

    private static void print(Db.Result r, int maxRows) {
        int n = r.columns.size();
        int[] w = new int[n];
        for (int c = 0; c < n; c++) w[c] = r.columns.get(c).length();
        int shown = Math.min(r.rows.size(), maxRows);
        for (int i = 0; i < shown; i++) {
            for (int c = 0; c < n; c++) w[c] = Math.max(w[c], cell(r.rows.get(i)[c]).length());
        }
        StringBuilder line = new StringBuilder();
        for (int c = 0; c < n; c++) line.append(String.format("%-" + w[c] + "s  ", r.columns.get(c)));
        System.out.println();
        System.out.println(line.toString().stripTrailing());
        System.out.println("-".repeat(line.toString().stripTrailing().length()));
        for (int i = 0; i < shown; i++) {
            line.setLength(0);
            for (int c = 0; c < n; c++) line.append(String.format("%-" + w[c] + "s  ", cell(r.rows.get(i)[c])));
            System.out.println(line.toString().stripTrailing());
        }
        System.out.println("(" + r.rows.size() + " rows" + (r.rows.size() > shown ? ", first " + shown + " shown" : "") + ")");
    }

    private static String cell(Object v) {
        String s = v == null ? "" : v.toString();
        return s.length() > 40 ? s.substring(0, 37) + "..." : s;
    }

    private static Integer pick(int max) throws IOException {
        String v = ask("Number (blank = back)");
        if (v == null || v.isEmpty()) return null;
        try {
            int i = Integer.parseInt(v.trim());
            if (i >= 1 && i <= max) return i - 1;
        } catch (NumberFormatException ignored) { }
        System.out.println("Enter a number from 1 to " + max + ".");
        return null;
    }

    private static String ask(String prompt) throws IOException {
        System.out.print(prompt + ": ");
        System.out.flush();
        String s = in.readLine();
        return s == null ? null : s.trim();
    }

    private static String askDefault(String prompt, String def) throws IOException {
        String s = ask(def == null || def.isEmpty() ? prompt : prompt + " [" + def + "]");
        if (s == null) throw new IOException("input closed");
        return s.isEmpty() ? (def == null ? "" : def) : s;
    }

}
