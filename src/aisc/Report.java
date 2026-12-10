package aisc;

import java.util.ArrayList;
import java.util.List;

/** A saved query the user can run from the Reports menu. */
public final class Report {

    /** A user-supplied value bound to one or more "?" markers. */
    public static final class Param {
        public final String label;
        public final String lookupSql;   // SELECT id, label (null = free text)
        public final String defaultText; // for free text
        public final boolean optional;   // adds an "(all)" choice bound as ''
        public final boolean integer;

        Param(String label, String lookupSql, String defaultText, boolean optional, boolean integer) {
            this.label = label;
            this.lookupSql = lookupSql;
            this.defaultText = defaultText;
            this.optional = optional;
            this.integer = integer;
        }
    }

    public final String title;
    public final String tags;         // which required category it covers
    public final String question;     // the question it answers, in plain words
    public final String sql;
    public final List<Param> params = new ArrayList<>();
    /** bind[i] = index of the Param bound to the i-th "?" marker. */
    public int[] bind = new int[0];

    public Report(String title, String tags, String question, String sql) {
        this.title = title;
        this.tags = tags;
        this.question = question;
        this.sql = sql;
    }

    public Report choice(String label, String lookupSql, boolean optional) {
        params.add(new Param(label, lookupSql, null, optional, false));
        return this;
    }

    public Report text(String label, String def) {
        params.add(new Param(label, null, def, false, false));
        return this;
    }

    public Report number(String label, String def) {
        params.add(new Param(label, null, def, false, true));
        return this;
    }

    public Report bind(int... order) {
        bind = order;
        return this;
    }

    @Override public String toString() { return title; }
}
