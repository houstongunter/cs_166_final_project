package aisc;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** The principal entities and relationship tables managed by the app. */
public final class Entities {

    private Entities() {}

    // ---- lookup lists for foreign keys: SELECT id, label
    static final String MEMBERS =
            "SELECT member_id, first_name || ' ' || last_name || '  (#' || member_id || ', ' || status || ')' "
          + "FROM member ORDER BY first_name, last_name";
    static final String BOARD =
            "SELECT b.member_id, m.first_name || ' ' || m.last_name || ' - ' || b.position_title "
          + "|| CASE WHEN b.term_end IS NULL OR b.term_end >= CURRENT_DATE THEN '' "
          + "        ELSE ' (term ended ' || b.term_end || ')' END "
          + "FROM board_member b JOIN member m USING (member_id) "
          + "ORDER BY (b.term_end IS NULL OR b.term_end >= CURRENT_DATE) DESC, b.term_start DESC, m.first_name";
    static final String PMS =
            "SELECT pm.member_id, m.first_name || ' ' || m.last_name || '  (#' || pm.member_id || ')' "
          + "FROM project_manager pm JOIN member m USING (member_id) ORDER BY m.first_name, m.last_name";
    static final String BRANCHES = "SELECT branch_id, name FROM branch ORDER BY name";
    static final String EVENTS =
            "SELECT event_id, title || '  [' || to_char(start_time, 'YYYY-MM-DD HH24:MI') || ']' "
          + "FROM event ORDER BY start_time DESC";
    static final String PROJECTS =
            "SELECT project_id, title || ' (' || academic_term || ', ' || status || ')' "
          + "FROM project_cycle ORDER BY start_date DESC, title";

    static final String TERM_RE = "^(Fall|Winter|Spring|Summer) [0-9]{4}$";
    static final String TERM_WHY = "use the form \"Fall 2026\" (Fall/Winter/Spring/Summer + year).";
    static final String EMAIL_RE = "(?i)^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$";

    public static List<EntityDef> all() {
        List<EntityDef> list = new ArrayList<>();
        list.add(members());
        list.add(boardMembers());
        list.add(projectManagers());
        list.add(branches());
        list.add(branchTeams());
        list.add(events());
        list.add(attendance());
        list.add(projectCycles());
        list.add(participants());
        list.add(tasks());
        list.add(documents());
        return list;
    }

    // ------------------------------------------------------------ Member
    static EntityDef members() {
        EntityDef d = new EntityDef("Members", "member",
                "Everyone in the club. Search by name, email, major or ID; the table also shows branches and attendance.");
        d.add(Field.integer("member_id", "Member ID").autoId())
         .add(Field.text("first_name", "First name", 50).required())
         .add(Field.text("last_name", "Last name", 50).required())
         .add(Field.text("email", "Email", 255).required()
                 .pattern(EMAIL_RE, "enter a valid email like name@ucr.edu."))
         .add(Field.text("major", "Major", 100))
         .add(Field.date("graduation_date", "Graduation date"))
         .add(Field.date("join_date", "Join date").required().withDefault().hint("YYYY-MM-DD (blank = today)"))
         .add(Field.choice("status", "Status", "Active", "Inactive", "Alumni").required().withDefault());
        d.listSelect =
              "SELECT m.member_id, m.first_name, m.last_name, m.email, m.major, m.status,\n"
            + "       m.join_date, m.graduation_date,\n"
            + "       (SELECT count(*) FROM attends a WHERE a.member_id = m.member_id) AS events_attended,\n"
            + "       (SELECT string_agg(br.name, ', ' ORDER BY br.name)\n"
            + "          FROM belongs_to bt JOIN branch br USING (branch_id)\n"
            + "         WHERE bt.member_id = m.member_id) AS branches\n"
            + "FROM member m";
        d.searchExpr = "concat_ws(' ', m.member_id, m.first_name, m.last_name, m.email, m.major)";
        d.searchHint = "name, email, major or ID";
        d.filterLabel = "Status";
        d.filterExpr = "m.status";
        d.filterChoices = new String[]{"Active", "Inactive", "Alumni"};
        d.orderBy = "ORDER BY m.last_name, m.first_name";
        return d;
    }

    // ------------------------------------------------------------ BoardMember
    static EntityDef boardMembers() {
        EntityDef d = new EntityDef("Board Members", "board_member",
                "Officers (BoardMember ISA Member). Use the main menu option to hand over the presidency.");
        d.add(Field.lookup("member_id", "Member", MEMBERS).key())
         .add(Field.text("position_title", "Position title", 60).required())
         .add(Field.date("term_start", "Term start").required())
         .add(Field.date("term_end", "Term end").hint("YYYY-MM-DD (blank = still serving)"));
        d.listSelect =
              "SELECT b.member_id, m.first_name || ' ' || m.last_name AS name, b.position_title,\n"
            + "       b.term_start, b.term_end,\n"
            + "       CASE WHEN b.term_start <= CURRENT_DATE AND (b.term_end IS NULL OR b.term_end >= CURRENT_DATE)\n"
            + "            THEN 'Current' ELSE 'Former' END AS term_status,\n"
            + "       (p.member_id IS NOT NULL) AS president, br.name AS branch_led,\n"
            + "       (SELECT count(*) FROM event e WHERE e.runner_id = b.member_id) AS events_run\n"
            + "FROM board_member b\n"
            + "JOIN member m USING (member_id)\n"
            + "LEFT JOIN president p USING (member_id)\n"
            + "LEFT JOIN branch br ON br.lead_id = b.member_id";
        d.searchExpr = "concat_ws(' ', b.member_id, m.first_name, m.last_name, b.position_title, br.name)";
        d.searchHint = "name, position or branch";
        d.filterLabel = "Term";
        d.filterExpr = "CASE WHEN b.term_start <= CURRENT_DATE AND (b.term_end IS NULL OR b.term_end >= CURRENT_DATE) "
                     + "THEN 'Current' ELSE 'Former' END";
        d.filterChoices = new String[]{"Current", "Former"};
        d.orderBy = "ORDER BY b.term_start DESC, (p.member_id IS NULL), b.position_title";
        return d;
    }

    /**
     * Presidential handover as ONE transaction: give the new person the
     * President title, move the single president row to them, and retitle
     * the outgoing President. Any trigger failure rolls everything back.
     */
    static void makePresident(Object newId, String oldTitle) throws Exception {
        Db.Result currentPresident = Db.executeQuery("SELECT member_id FROM president", List.of());
        Object oldId = currentPresident.rows.isEmpty() ? null : currentPresident.rows.get(0)[0];
        if (oldId != null && oldId.toString().equals(newId.toString())) {
            throw new Exception("This member is already the President.");
        }
        if (oldId != null && (oldTitle == null || oldTitle.isBlank() || oldTitle.equalsIgnoreCase("President"))) {
            throw new Exception("Enter a different title for the outgoing President.");
        }
        Connection c = Db.get();
        c.setAutoCommit(false);
        try {
            handover(newId, oldId, oldTitle);
            c.commit();
        } catch (SQLException e) {
            c.rollback();
            throw e;
        } finally {
            c.setAutoCommit(true);
        }
    }

    /** The three statements of a handover; the caller owns the transaction. */
    static void handover(Object newId, Object oldId, String oldTitle) throws SQLException {
        Db.update("UPDATE board_member SET position_title = 'President' WHERE member_id = ?", newId);
        if (oldId == null) {
            Db.update("INSERT INTO president (member_id) VALUES (?)", newId);
        } else {
            Db.update("UPDATE president SET member_id = ? WHERE member_id = ?", newId, oldId);
            Db.update("UPDATE board_member SET position_title = ? WHERE member_id = ?", oldTitle, oldId);
        }
    }

    // ------------------------------------------------------------ ProjectManager
    static EntityDef projectManagers() {
        EntityDef d = new EntityDef("Project Managers", "project_manager",
                "Members appointed to manage project cycles (ProjectManager ISA Member). The President cannot be one.");
        d.add(Field.lookup("member_id", "Member", MEMBERS).key())
         .add(Field.date("date_appointed", "Date appointed").required().withDefault()
                 .hint("YYYY-MM-DD (blank = today)"));
        d.listSelect =
              "SELECT pm.member_id, m.first_name || ' ' || m.last_name AS name, m.status, pm.date_appointed,\n"
            + "       count(pc.project_id) AS cycles_managed,\n"
            + "       count(pc.project_id) FILTER (WHERE pc.status IN ('Planned','Active')) AS open_cycles\n"
            + "FROM project_manager pm\n"
            + "JOIN member m USING (member_id)\n"
            + "LEFT JOIN project_cycle pc ON pc.manager_id = pm.member_id";
        d.searchExpr = "concat_ws(' ', pm.member_id, m.first_name, m.last_name)";
        d.searchHint = "name or ID";
        d.groupBy = "GROUP BY pm.member_id, m.first_name, m.last_name, m.status, pm.date_appointed";
        d.orderBy = "ORDER BY name";
        return d;
    }

    // ------------------------------------------------------------ Branch
    static EntityDef branches() {
        EntityDef d = new EntityDef("Branches", "branch",
                "Club branches, each led by one serving board member (InChargeOf). The President leads no branch.");
        d.add(Field.integer("branch_id", "Branch ID").autoId())
         .add(Field.text("name", "Name", 60).required())
         .add(Field.area("description", "Description"))
         .add(Field.lookup("lead_id", "Branch lead", BOARD).required());
        d.listSelect =
              "SELECT br.branch_id, br.name, m.first_name || ' ' || m.last_name AS lead,\n"
            + "       b.position_title AS lead_position,\n"
            + "       (SELECT count(*) FROM belongs_to bt WHERE bt.branch_id = br.branch_id) AS team_size,\n"
            + "       br.description\n"
            + "FROM branch br\n"
            + "JOIN board_member b ON b.member_id = br.lead_id\n"
            + "JOIN member m ON m.member_id = br.lead_id";
        d.searchExpr = "concat_ws(' ', br.name, br.description, m.first_name, m.last_name)";
        d.searchHint = "branch or lead name";
        d.orderBy = "ORDER BY br.name";
        return d;
    }

    // ------------------------------------------------------------ BelongsTo
    static EntityDef branchTeams() {
        EntityDef d = new EntityDef("Branch Teams", "belongs_to",
                "Which members are on which branch team (BelongsTo, many-to-many). Only Active members can join.");
        d.add(Field.lookup("member_id", "Member", MEMBERS).key())
         .add(Field.lookup("branch_id", "Branch", BRANCHES).key());
        d.listSelect =
              "SELECT bt.member_id, bt.branch_id, br.name AS branch,\n"
            + "       m.first_name || ' ' || m.last_name AS member, m.email, m.status\n"
            + "FROM belongs_to bt\n"
            + "JOIN member m USING (member_id)\n"
            + "JOIN branch br USING (branch_id)";
        d.searchExpr = "concat_ws(' ', br.name, m.first_name, m.last_name, m.email)";
        d.searchHint = "branch or member";
        d.orderBy = "ORDER BY br.name, m.last_name";
        return d;
    }

    // ------------------------------------------------------------ Event
    static EntityDef events() {
        EntityDef d = new EntityDef("Events", "event",
                "Meetings, workshops, speakers and socials. Each is run by a board member serving on that date (RunsEvent).");
        d.add(Field.integer("event_id", "Event ID").autoId())
         .add(Field.text("title", "Title", 150).required())
         .add(Field.choice("event_type", "Type",
                 "General Meeting", "Workshop", "Speaker", "Social", "Hackathon", "Other").required())
         .add(Field.text("academic_term", "Academic term", 12).required()
                 .pattern(TERM_RE, TERM_WHY).hint("e.g. Winter 2027"))
         .add(Field.text("location", "Location", 100).required())
         .add(Field.timestamp("start_time", "Starts").required())
         .add(Field.timestamp("end_time", "Ends").required())
         .add(Field.lookup("runner_id", "Run by", BOARD).required());
        d.listSelect =
              "SELECT e.event_id, e.title, e.event_type, e.academic_term, e.location,\n"
            + "       e.start_time, e.end_time, r.first_name || ' ' || r.last_name AS run_by,\n"
            + "       count(a.member_id) AS attendance\n"
            + "FROM event e\n"
            + "JOIN member r ON r.member_id = e.runner_id\n"
            + "LEFT JOIN attends a ON a.event_id = e.event_id";
        d.searchExpr = "concat_ws(' ', e.event_id, e.title, e.academic_term, e.location, r.first_name, r.last_name)";
        d.searchHint = "title, term, location or runner";
        d.filterLabel = "Type";
        d.filterExpr = "e.event_type";
        d.filterChoices = new String[]{"General Meeting", "Workshop", "Speaker", "Social", "Hackathon", "Other"};
        d.groupBy = "GROUP BY e.event_id, r.first_name, r.last_name";
        d.orderBy = "ORDER BY e.start_time DESC";
        return d;
    }

    // ------------------------------------------------------------ Attends
    static EntityDef attendance() {
        EntityDef d = new EntityDef("Attendance", "attends",
                "Event check-ins (Attends, many-to-many). Only Active members; the check-in must fall during the event.");
        d.add(Field.lookup("member_id", "Member", MEMBERS).key())
         .add(Field.lookup("event_id", "Event", EVENTS).key())
         .add(Field.timestamp("check_in_time", "Check-in time").required().withDefault()
                 .hint("YYYY-MM-DD HH:MM (blank = now)"));
        d.listSelect =
              "SELECT a.member_id, a.event_id, e.title AS event, e.academic_term,\n"
            + "       m.first_name || ' ' || m.last_name AS member, m.email, a.check_in_time\n"
            + "FROM attends a\n"
            + "JOIN member m USING (member_id)\n"
            + "JOIN event e USING (event_id)";
        d.searchExpr = "concat_ws(' ', e.title, e.academic_term, m.first_name, m.last_name, m.email)";
        d.searchHint = "event, term or member";
        d.orderBy = "ORDER BY a.check_in_time DESC";
        return d;
    }

    // ------------------------------------------------------------ ProjectCycle
    static EntityDef projectCycles() {
        EntityDef d = new EntityDef("Project Cycles", "project_cycle",
                "Quarter-long member projects, each managed by a project manager (Manages). Capacity is enforced.");
        d.add(Field.integer("project_id", "Project ID").autoId())
         .add(Field.text("title", "Title", 150).required())
         .add(Field.text("topic_area", "Topic area", 60))
         .add(Field.text("academic_term", "Academic term", 12).required()
                 .pattern(TERM_RE, TERM_WHY).hint("e.g. Winter 2027"))
         .add(Field.date("start_date", "Start date").required())
         .add(Field.date("end_date", "End date").required())
         .add(Field.choice("status", "Status", "Planned", "Active", "Completed", "Cancelled").required().withDefault())
         .add(Field.integer("max_members", "Max members").required())
         .add(Field.lookup("manager_id", "Project manager", PMS).required());
        d.listSelect =
              "SELECT pc.project_id, pc.title, pc.topic_area, pc.academic_term, pc.status,\n"
            + "       pc.start_date, pc.end_date, m.first_name || ' ' || m.last_name AS manager,\n"
            + "       count(pi.member_id) AS participants, pc.max_members\n"
            + "FROM project_cycle pc\n"
            + "JOIN member m ON m.member_id = pc.manager_id\n"
            + "LEFT JOIN participates_in pi ON pi.project_id = pc.project_id";
        d.searchExpr = "concat_ws(' ', pc.project_id, pc.title, pc.topic_area, pc.academic_term, m.first_name, m.last_name)";
        d.searchHint = "title, topic, term or manager";
        d.filterLabel = "Status";
        d.filterExpr = "pc.status";
        d.filterChoices = new String[]{"Planned", "Active", "Completed", "Cancelled"};
        d.groupBy = "GROUP BY pc.project_id, m.first_name, m.last_name";
        d.orderBy = "ORDER BY pc.start_date DESC, pc.title";
        return d;
    }

    // ------------------------------------------------------------ ParticipatesIn
    static EntityDef participants() {
        EntityDef d = new EntityDef("Project Participants", "participates_in",
                "Members working on project cycles (ParticipatesIn, many-to-many). Projects must be open and not full.");
        d.add(Field.lookup("member_id", "Member", MEMBERS).key())
         .add(Field.lookup("project_id", "Project cycle", PROJECTS).key());
        d.listSelect =
              "SELECT pi.member_id, pi.project_id, pc.title AS project, pc.academic_term, pc.status,\n"
            + "       m.first_name || ' ' || m.last_name AS member, m.email\n"
            + "FROM participates_in pi\n"
            + "JOIN member m USING (member_id)\n"
            + "JOIN project_cycle pc USING (project_id)";
        d.searchExpr = "concat_ws(' ', pc.title, pc.academic_term, m.first_name, m.last_name, m.email)";
        d.searchHint = "project, term or member";
        d.orderBy = "ORDER BY pc.start_date DESC, pc.title, m.last_name";
        return d;
    }

    // ------------------------------------------------------------ Task
    static EntityDef tasks() {
        EntityDef d = new EntityDef("Tasks", "task",
                "Board to-dos (AssignedBy / AssignedTo). Both people must still be serving on the due date.");
        d.add(Field.integer("task_id", "Task ID").autoId())
         .add(Field.text("title", "Title", 150).required())
         .add(Field.date("due_date", "Due date"))
         .add(Field.choice("priority", "Priority", "Medium", "Low", "High").required().withDefault())
         .add(Field.choice("status", "Status", "To Do", "In Progress", "Done").required().withDefault())
         .add(Field.lookup("assigned_by", "Assigned by", BOARD).required())
         .add(Field.lookup("assigned_to", "Assigned to", BOARD).required());
        d.listSelect =
              "SELECT t.task_id, t.title, t.due_date, t.priority, t.status,\n"
            + "       CASE WHEN t.status <> 'Done' AND t.due_date < CURRENT_DATE THEN 'OVERDUE' ELSE '' END AS flag,\n"
            + "       ab.first_name || ' ' || ab.last_name AS assigned_by_name,\n"
            + "       ato.first_name || ' ' || ato.last_name AS assigned_to_name\n"
            + "FROM task t\n"
            + "JOIN member ab  ON ab.member_id  = t.assigned_by\n"
            + "JOIN member ato ON ato.member_id = t.assigned_to";
        d.searchExpr = "concat_ws(' ', t.task_id, t.title, ab.first_name, ab.last_name, ato.first_name, ato.last_name)";
        d.searchHint = "title or person";
        d.filterLabel = "Status";
        d.filterExpr = "t.status";
        d.filterChoices = new String[]{"To Do", "In Progress", "Done"};
        d.orderBy = "ORDER BY (t.status = 'Done'), t.due_date NULLS LAST";
        return d;
    }

    // ------------------------------------------------------------ Document
    static EntityDef documents() {
        EntityDef d = new EntityDef("Documents", "document",
                "Minutes, budgets, proposals and slides, each uploaded by a board member (UploadedBy).");
        d.add(Field.integer("document_id", "Document ID").autoId())
         .add(Field.text("title", "Title", 150).required())
         .add(Field.choice("document_type", "Type",
                 "Minutes", "Budget", "Funding Proposal", "Report", "Slides", "Other").required())
         .add(Field.text("link", "Link", 500).required()
                 .pattern("(?i)^https?://\\S+$", "must be a web link starting with http:// or https://."))
         .add(Field.text("academic_year", "Academic year", 9).required()
                 .pattern("^[0-9]{4}-[0-9]{4}$", "use the form 2026-2027.").hint("e.g. 2026-2027"))
         .add(Field.lookup("uploaded_by", "Uploaded by", BOARD).required());
        d.listSelect =
              "SELECT d.document_id, d.title, d.document_type, d.academic_year,\n"
            + "       m.first_name || ' ' || m.last_name AS uploaded_by_name, d.link\n"
            + "FROM document d\n"
            + "JOIN member m ON m.member_id = d.uploaded_by";
        d.searchExpr = "concat_ws(' ', d.document_id, d.title, d.academic_year, m.first_name, m.last_name)";
        d.searchHint = "title, year or uploader";
        d.filterLabel = "Type";
        d.filterExpr = "d.document_type";
        d.filterChoices = new String[]{"Minutes", "Budget", "Funding Proposal", "Report", "Slides", "Other"};
        d.orderBy = "ORDER BY d.academic_year DESC, d.title";
        return d;
    }
}
