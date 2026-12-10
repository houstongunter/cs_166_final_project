# AISC Club Manager — CS166 Phase 2 (Parts A and B)

The database and Java/JDBC application layer for the Artificial Intelligence Student Collective (AISC). It includes a Swing home screen and an optional text-menu front end, with screens for member, board-member, event, project-cycle, branch, task, document and report workflows.
It keeps all its data in PostgreSQL and talks to it through JDBC.
Officers can manage members, the board, branches, events, check-ins, project
cycles, tasks and documents, and they can run 7 built-in reports.

```
phase2/
├── README.md                  this file
├── setup_db.sh                recreate the database: schema + sample data
├── run.sh / run.bat           compile and start the app (or --selftest)
├── lib/
│   └── postgresql-42.7.4.jar  PostgreSQL JDBC driver
├── sql/
│   ├── 01_schema.sql          Phase 1 DDL (unchanged): 12 tables, 11 triggers, indexes, view
│   ├── aisc_data.sql           fixed mock data used by setup_db.sh
├── src/aisc/                  core Java source and app entry points (package aisc)
└── src/ManagementScreens/     Swing management screens (package aisc)
```

## 1. Requirements

* PostgreSQL 13 or newer (tested on 16)
* JDK 11 or newer (tested on OpenJDK 21). Run `javac -version` to check.
* Python 3 is needed only if you want to regenerate the sample data.

## 2. Part A: create and fill the database

The database itself must exist first. Both SQL scripts drop or empty their own
objects, so you can re-run them at any time, for example right before the demo.

**On your own machine:**

```bash
createdb aisc
cd phase2
bash setup_db.sh                       # uses PGHOST / PGPORT / PGUSER / PGDATABASE if set
```

Or run the two files by hand:

```bash
psql -d aisc -f sql/01_schema.sql
psql -d aisc -f sql/aisc_data.sql
```

**On the CS166 lab server** (where PostgreSQL runs under your own account):
start your server the way the labs do, then
`createdb -h localhost -p $PGPORT aisc` and
`PGHOST=localhost PGDATABASE=aisc bash setup_db.sh`.
Use the same `PGHOST`, `PGPORT`, `PGDATABASE`, and `PGUSER` settings when starting the application.

`setup_db.sh` ends by printing the row count of each table. Expected counts:
member 64, board_member 7, event 29, attends 392, project_cycle 12,
participates_in 48, task 33, document 22.

### Sample data

`sql/aisc_data.sql` is the fixed mock dataset loaded by `setup_db.sh`. It includes
members, one president, seven board members, six branches, project managers,
events, attendance, project participation, tasks, and documents. It resets the
identity sequences after loading explicit IDs so subsequent inserts continue
from the existing data.

The repository also contains `sql/02_sample_data.sql` and
`sql/generate_sample_data.py` as an alternate generated dataset. The generator
can make a much larger deterministic dataset with a fixed seed, but it is not
used by the default setup script.

### Schema changes since Phase 1

**None.** `sql/01_schema.sql` is the approved Phase 1 `aisc_schema.sql`, byte for byte.
The app works within its constraints and triggers and doesn't loosen them.
The only new database work is the sample-data script. (The Phase 1 feedback on
the ERD markers changes the diagram's notation only, not the tables.)

## 3. Run the application

```bash
cd phase2
bash run.sh            # Linux / macOS   (Windows: run.bat)
```

`run.sh` compiles `src/aisc/*.java` and `src/ManagementScreens/*.java` into `bin/` and opens the GUI home screen.
Choose **Manage Data** to open a data-management screen or **Run Reports** to
choose and run a query. The application reads PostgreSQL's `PGHOST`, `PGPORT`,
`PGDATABASE`, `PGUSER`, and `PGPASSWORD` environment variables, matching
`setup_db.sh`/`psql`. Defaults are `localhost`, `5432`, `aisc`, your
operating-system username, and a blank password. Set the same variables before
both `bash setup_db.sh` and `bash run.sh` so the application uses the database
that received the sample data. If a variable was set only for the setup command,
set/export it again before starting the application.

The previous text menu is still available with:

```bash
bash run.sh --cli
```

To compile by hand:

```bash
javac -d bin -cp "lib/*" src/aisc/*.java src/ManagementScreens/*.java
java  -cp "bin:lib/*" aisc.Main          # Windows: "bin;lib/*"
```

The standalone GUI screens can be launched after compiling:

```bash
java -cp "bin:lib/*" aisc.MemberManagementFrame
java -cp "bin:lib/*" aisc.EventManagementFrame
java -cp "bin:lib/*" aisc.ProjectCycleManagementFrame
java -cp "bin:lib/*" aisc.BranchManagementFrame
java -cp "bin:lib/*" aisc.DocumentManagementFrame
java -cp "bin:lib/*" aisc.BoardMemberManagementFrame
java -cp "bin:lib/*" aisc.TaskManagementFrame
java -cp "bin:lib/*" aisc.ReportManagementFrame
```

On Windows, replace the classpath `:` with `;`. The home screen also provides
navigation to the data screens and reports; individual screens can still be
launched directly for development.

### Automated checks

```bash
bash run.sh --selftest
```

The self-test runs 36 checks through the same JDBC code that the menu uses.
It uses the same connection defaults. Everything runs in one transaction
that is rolled back, so the data doesn't change. The checks cover:

* every table's search query and every report (each must return rows on the sample data)
* client-side validation (bad email, impossible date, missing name, non-number)
* that SQL-injection text is stored as plain data
* insert → load → update → delete
* each integrity error and the message the user sees for it (see section 5)
* the presidential handover transaction, including the rollback when it fails

The last run (2026-12-10, PostgreSQL 16, OpenJDK 21) passed 36 of 36.

## 4. Part B: what the application does

The main menu has three options: **Manage a table**, **Run a report** and
**Hand over the presidency**. "Manage a table" covers these 11 tables:

| Table | Search shows | Filter |
|---|---|---|
| member | branches and attendance count | status |
| board_member | current/former, President, branch led, events run | current/former |
| project_manager | cycles managed | |
| branch | lead and team size | |
| belongs_to (M:N member↔branch) | member and branch names | |
| event | runner and attendance | type |
| attends (M:N check-ins) | event and member names | |
| project_cycle | manager, participants / capacity | status |
| participates_in (M:N member↔project) | project and member names | |
| task | names, overdue flag | status |
| document | uploader | type |

Each table has the same four actions:

* **Search (s):** type text that matches across the joined columns (for example an event's runner name or a member's branch), plus an optional filter.
* **Add (a):** you're asked for each field, and `*` marks a required one. For a foreign key, type `?` to list the valid IDs with names.
* **Update (u):** enter the record's ID, then press Enter to keep a value or type a new one (`-` clears it).
* **Delete (d):** enter the ID and confirm. If other records still refer to it, the app says which kind.

Every success or error is printed in plain words.

### Reports (Part B.5)

Choose **Run a report**, pick a number, and answer the parameter prompts
(for example, pick a term from the numbered list). The results print as a table.

| # | Report | Required category it covers |
|---|---|---|
| 1 | Event details and check-ins (pick an event) | **Join** of 5 relations |
| 2 | Attendance leaderboard (term, top N) | **Ranking** (`RANK()`), aggregate |
| 3 | Project cycles and their teams (status) | **Additional**: join, outer join, `string_agg` |
| 4 | Active members who never attended | **Subquery** (`NOT EXISTS`) |
| 5 | Which event types draw the biggest crowds (term) | **Aggregate**: `COUNT`, `SUM`, `AVG`, `MIN`, `MAX` |
| 6 | Members who attended **all** general meetings (term) | **Division** (double `NOT EXISTS`) |

Reports 1, 2, 3 and 4 are Q1, Q2, Q3 and Q5 from the requirements document.

## 5. Validation, integrity and errors (Parts B and F)

There are two layers.

1. **In the form, before any SQL runs:** required fields, whole numbers,
   real dates (`2026-02-30` is rejected), date-time format, email format, the
   term format (`Fall 2026`), the academic-year format and maximum lengths.
   All problems are listed at once.
2. **In PostgreSQL:** PK, FK, UNIQUE, CHECK and the 11 business-rule triggers.
   `Db.friendly()` turns each error into a plain sentence, using the constraint
   name and the SQLSTATE:

| What the user tries | SQLSTATE | Message shown |
|---|---|---|
| duplicate email (any letter case) | 23505 | "Another member already uses this email address…" |
| delete a member who has check-ins | 23503 | "…attendance (check-in) records still refer to it. Remove or reassign those first." |
| point at a record that no longer exists | 23503 | "The selected board member does not exist…" |
| event ends before it starts | 23514 | "The event must end after it starts." |
| Alumni member checks in | P0001 | "Business rule: Member 2 is not Active and cannot check in" |
| join a full project | P0001 | "Business rule: Project 25 is full (max_members = 5)" |
| add a second President | 23505 | "The club already has a President. Use the handover option…" |
| lose the connection | 08xxx | "Cannot reach the database server…" (the error is shown; restart the app after fixing the connection) |

**Every value the user enters goes through a `PreparedStatement` parameter.**
The table and column names in the generated SQL come only from the program's
own definitions in `Entities.java` and never from user input.

**Transaction:** the menu option *Hand over the presidency* moves the presidency in one
transaction. It sets the new person's title to President, moves the single
`president` row and retitles the outgoing President. If any trigger objects
(for example, because the new person leads a branch or is a project manager),
the whole handover is rolled back.

## 6. Code map

| File | Role |
|---|---|
| `Main.java` | GUI home-screen launcher, `--cli` text-menu option, `--selftest` switch |
| `HomeFrame.java` | home navigation to data management and reports |
| `MemberManagementFrame.java` | standalone GUI to add members, update their status and remove them |
| `EventManagementFrame.java` | standalone GUI to add/delete events, choose the runner and record attendance |
| `BoardMemberManagementFrame.java` | standalone GUI to add an existing member to the board |
| `TaskManagementFrame.java` | standalone GUI to create tasks and assign board members as assigner and assignee |
| `ReportManagementFrame.java` | standalone GUI to select, parameterize and run all seven reports |
| `ProjectCycleManagementFrame.java` | standalone GUI to add project cycles, update status and enroll participants |
| `BranchManagementFrame.java` | standalone GUI to add/delete branches, change leads and manage branch teams |
| `DocumentManagementFrame.java` | standalone GUI to add/delete documents and require an uploader when adding |
| `Db.java` | JDBC connection, parameterized query helpers, error translation |
| `Field.java`, `EntityDef.java`, `Entities.java` | description of each table (columns, lookups, search SQL), plus the handover transaction |
| `Crud.java` | validation and the generic INSERT / SELECT / UPDATE / DELETE |
| `Item.java` | an (id, label) pair used for foreign-key lookups |
| `Report.java`, `Reports.java` | the 7 reports |
| `SelfTest.java` | the automated checks |

A GUI only needs to call `Crud.parse`, `Crud.insert/update/delete/load`,
`Db.executeQuery` and `Db.friendly`, and to read `Entities.all()` and `Reports.all()`.

## 7. Sending the project by email

Gmail and most school mail servers block zip files that contain `.jar` or
`.sh` files, and this project has both (`lib/*.jar`, `setup_db.sh`, `run.sh`).
To share it, upload the zip to Google Drive or Gradescope and send the link,
or push the folder to a private GitHub repository. Don't rename the files to
get around the filter, because the app needs the jars to run.
