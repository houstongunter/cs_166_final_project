package aisc;

import java.util.ArrayList;
import java.util.List;

/**
 * The application's reports. Every user value is a "?" parameter.
 * Optional filters use the pattern  (? = '' OR col = ?)  where '' means "all".
 *
 * Coverage of the Phase 2 Part B categories:
 *   1 join, 2 ranking, 3 additional (project teams), 4 subquery,
 *   5 aggregate, 6 division ("all")
 */
public final class Reports {

    private Reports() {}

    /** Terms that have already started, newest first. */
    static final String TERMS_PAST =
            "SELECT academic_term, academic_term FROM event WHERE start_time < LOCALTIMESTAMP "
          + "GROUP BY academic_term ORDER BY min(start_time) DESC";
    static final String PROJECT_STATUSES =
            "SELECT s, s FROM (VALUES (1, 'Planned'), (2, 'Active'), (3, 'Completed'), (4, 'Cancelled')) v(o, s) ORDER BY o";
    static final String BRANCH_LEADS =
            "SELECT b.member_id, mb.first_name || ' ' || mb.last_name || ' - ' || br.name "
          + "FROM board_member b "
          + "JOIN member mb ON mb.member_id = b.member_id "
          + "JOIN branch br ON br.lead_id = b.member_id "
          + "ORDER BY br.name";

    public static List<Report> all() {
        List<Report> r = new ArrayList<>();

        r.add(new Report("1. Event details and check-ins", "Join (5 relations)",
                "For one event: when and where it was, who ran it, and the name and email of everyone who checked in.",
                "SELECT e.title AS event,\n"
              + "       to_char(e.start_time, 'YYYY-MM-DD HH24:MI') AS starts,\n"
              + "       e.location,\n"
              + "       r.first_name || ' ' || r.last_name AS run_by,\n"
              + "       b.position_title AS runner_position,\n"
              + "       m.first_name || ' ' || m.last_name AS attendee,\n"
              + "       m.email,\n"
              + "       to_char(a.check_in_time, 'HH24:MI:SS') AS checked_in\n"
              + "FROM event e\n"
              + "JOIN board_member b ON b.member_id = e.runner_id\n"
              + "JOIN member r       ON r.member_id = e.runner_id\n"
              + "LEFT JOIN attends a ON a.event_id  = e.event_id\n"
              + "LEFT JOIN member m  ON m.member_id = a.member_id\n"
              + "WHERE e.event_id = ?\n"
              + "ORDER BY a.check_in_time")
                .choice("Event", Entities.EVENTS + "", false).bind(0));

        r.add(new Report("2. Attendance leaderboard", "Ranking + aggregate",
                "Rank members by how many events they attended (ties share a rank), optionally for one term.",
                "SELECT * FROM (\n"
              + "  SELECT RANK() OVER (ORDER BY count(*) DESC) AS rank,\n"
              + "         m.member_id,\n"
              + "         m.first_name || ' ' || m.last_name AS member,\n"
              + "         m.status,\n"
              + "         count(*) AS events_attended,\n"
              + "         count(*) FILTER (WHERE e.event_type = 'General Meeting') AS general_meetings,\n"
              + "         to_char(max(a.check_in_time), 'YYYY-MM-DD') AS last_seen\n"
              + "  FROM attends a\n"
              + "  JOIN member m ON m.member_id = a.member_id\n"
              + "  JOIN event e  ON e.event_id  = a.event_id\n"
              + "  WHERE (? = '' OR e.academic_term = ?)\n"
              + "  GROUP BY m.member_id\n"
              + ") ranked\n"
              + "WHERE rank <= ?\n"
              + "ORDER BY rank, member")
                .choice("Term", TERMS_PAST, true).number("Show top N ranks", "20").bind(0, 0, 1));

        r.add(new Report("3. Project cycle enrollment", "Join + outer join + aggregate",
                "Every project cycle with its status, manager, and enrollment compared with capacity.",
                "SELECT pc.title, pc.academic_term, pc.status,\n"
              + "       mg.first_name || ' ' || mg.last_name AS manager,\n"
              + "       count(pi.member_id) || ' / ' || pc.max_members AS enrollment\n"
              + "FROM project_cycle pc\n"
              + "JOIN member mg ON mg.member_id = pc.manager_id\n"
              + "LEFT JOIN participates_in pi ON pi.project_id = pc.project_id\n"
              + "WHERE (? = '' OR pc.status = ?)\n"
              + "GROUP BY pc.project_id, mg.first_name, mg.last_name\n"
              + "ORDER BY pc.start_date DESC, pc.title")
                .choice("Status", PROJECT_STATUSES, true).bind(0, 0));

        r.add(new Report("4. Active members who never attended", "Member outreach",
                "Active members with no check-ins at all, oldest sign-ups first, so the outreach team can follow up.",
                "SELECT m.member_id,\n"
              + "       m.first_name || ' ' || m.last_name AS member,\n"
              + "       m.email, m.major, m.join_date,\n"
              + "       CURRENT_DATE - m.join_date AS days_since_joining\n"
              + "FROM member m\n"
              + "WHERE m.status = 'Active'\n"
              + "  AND NOT EXISTS (SELECT 1 FROM attends a WHERE a.member_id = m.member_id)\n"
              + "ORDER BY m.join_date"));

        r.add(new Report("5. Which event types draw the biggest crowds", "Aggregate (COUNT, SUM, AVG, MIN, MAX)",
                "For each event type: how many were held, total check-ins, and average / lowest / highest attendance.",
                "WITH per_event AS (\n"
              + "  SELECT e.event_id, e.event_type, e.academic_term, count(a.member_id) AS n\n"
              + "  FROM event e\n"
              + "  LEFT JOIN attends a ON a.event_id = e.event_id\n"
              + "  WHERE e.end_time < LOCALTIMESTAMP\n"
              + "  GROUP BY e.event_id\n"
              + ")\n"
              + "SELECT event_type,\n"
              + "       count(*)         AS events_held,\n"
              + "       sum(n)           AS total_checkins,\n"
              + "       round(avg(n), 1) AS avg_attendance,\n"
              + "       min(n)           AS lowest,\n"
              + "       max(n)           AS highest\n"
              + "FROM per_event\n"
              + "WHERE (? = '' OR academic_term = ?)\n"
              + "GROUP BY event_type\n"
              + "ORDER BY avg_attendance DESC")
                .choice("Term", TERMS_PAST, true).bind(0, 0));

        r.add(new Report("6. Members who attended ALL general meetings", "Division (NOT EXISTS ... NOT EXISTS)",
                "Members who checked in to every General Meeting held in the chosen term: \"for all meetings, the member attended\".",
                "SELECT m.member_id,\n"
              + "       m.first_name || ' ' || m.last_name AS member,\n"
              + "       m.email, m.status\n"
              + "FROM member m\n"
              + "WHERE NOT EXISTS (                         -- no meeting in the term ...\n"
              + "        SELECT 1 FROM event e\n"
              + "        WHERE e.academic_term = ?\n"
              + "          AND e.event_type = 'General Meeting'\n"
              + "          AND e.end_time < LOCALTIMESTAMP\n"
              + "          AND NOT EXISTS (                 -- ... that this member missed\n"
              + "                SELECT 1 FROM attends a\n"
              + "                WHERE a.event_id = e.event_id AND a.member_id = m.member_id))\n"
              + "  AND EXISTS (SELECT 1 FROM event e        -- and the term had meetings at all\n"
              + "              WHERE e.academic_term = ? AND e.event_type = 'General Meeting'\n"
              + "                AND e.end_time < LOCALTIMESTAMP)\n"
              + "ORDER BY m.last_name, m.first_name")
                .choice("Term", TERMS_PAST, false).bind(0, 0));

        r.add(new Report("7. Executive board member and branch team",
                "Additional: board member lookup, branch/team join",
                "For one executive board member, list the branch they lead and all general members on that branch team.",
                "SELECT b.member_id AS board_member_id,\n"
              + "       mb.first_name || ' ' || mb.last_name AS board_member,\n"
              + "       b.position_title,\n"
              + "       br.branch_id,\n"
              + "       br.name AS branch,\n"
              + "       m.member_id,\n"
              + "       m.first_name || ' ' || m.last_name AS member,\n"
              + "       m.email, m.status\n"
              + "FROM board_member b\n"
              + "JOIN member mb ON mb.member_id = b.member_id\n"
              + "JOIN branch br ON br.lead_id = b.member_id\n"
              + "JOIN belongs_to bt ON bt.branch_id = br.branch_id\n"
              + "JOIN member m ON m.member_id = bt.member_id\n"
              + "WHERE b.member_id = ?\n"
              + "ORDER BY m.last_name, m.first_name")
                .choice("Board member", BRANCH_LEADS, false).bind(0));

        return r;
    }
}
