-- =====================================================================
-- AISC schema: constraint and trigger tests.
-- Run right after aisc_schema.sql on the same database:
--     psql -d <dbname> -f aisc_constraint_tests.sql
-- Every line of output should say PASS. Everything runs in one
-- transaction that is rolled back, so no test data is left behind.
-- =====================================================================
SET client_min_messages = notice;
BEGIN;

-- ---------- valid sample data ----------
INSERT INTO member (member_id, first_name, last_name, email, major, graduation_date, join_date, status) VALUES
 (1,'Priya','Nair','pnair@ucr.edu','CS','2027-06-15','2023-09-25','Active'),
 (2,'Marcus','Lee','mlee@ucr.edu','DS','2027-06-15','2023-10-02','Active'),
 (3,'Sofia','Ramos','sramos@ucr.edu','CE','2028-06-15','2024-09-30','Active'),
 (4,'Jamal','Brooks','jbrooks@ucr.edu','Math','2028-06-15','2024-10-07','Active'),
 (5,'Ava','Chen','achen@ucr.edu','CS','2029-06-15','2025-09-29','Active'),
 (6,'Leo','Park','lpark@ucr.edu','CS','2026-06-15','2022-09-26','Alumni'),
 (7,'Nina','Patel','npatel@ucr.edu','Stats','2029-06-15','2025-10-01','Active');

INSERT INTO board_member VALUES
 (1,'President','2026-06-01',NULL),
 (2,'VP of Events','2026-06-01',NULL),
 (3,'Director of Projects','2026-06-01',NULL),
 (6,'Treasurer','2025-06-01','2026-05-31');
INSERT INTO member (member_id, first_name, last_name, email, status) VALUES (8,'Omar','Haddad','ohaddad@ucr.edu','Active');
INSERT INTO board_member VALUES (8,'Secretary','2026-06-01',NULL);
INSERT INTO president VALUES (1);
INSERT INTO project_manager VALUES (3,'2026-08-01'),(4,'2026-08-01');
INSERT INTO branch (branch_id,name,description,lead_id) VALUES
 (1,'Events','Runs meetings and socials',2),
 (2,'Projects','Runs AI/ML project cycles',3);
INSERT INTO event (event_id,title,event_type,academic_term,location,start_time,end_time,runner_id) VALUES
 (1,'Fall Kickoff','General Meeting','Fall 2026','WCH 143','2026-10-01 18:00','2026-10-01 19:30',2),
 (2,'Intro to PyTorch','Workshop','Fall 2026','Online','2026-10-15 18:00','2026-10-15 20:00',3),
 (3,'Winter Hackathon','Hackathon','Winter 2027','Bourns A265','2027-01-20 09:00','2027-01-21 17:00',2);
INSERT INTO attends VALUES (4,1,'2026-10-01 18:05'),(5,1,'2026-10-01 18:10'),(5,2,'2026-10-15 18:02');
INSERT INTO belongs_to VALUES (4,1),(5,1),(7,2);
INSERT INTO project_cycle (project_id,title,topic_area,academic_term,start_date,end_date,status,max_members,manager_id) VALUES
 (1,'Sign Language Classifier','Computer Vision','Fall 2026','2026-10-05','2026-12-05','Active',2,3),
 (2,'Course Q&A Chatbot','NLP','Winter 2027','2027-01-10','2027-03-10','Planned',5,3),
 (3,'Old Project','NLP','Spring 2026','2026-04-01','2026-06-01','Completed',5,4);
INSERT INTO participates_in VALUES (4,1),(5,1),(7,2);
-- Rows above were loaded with explicit ids, so move each identity counter past them.
SELECT setval(pg_get_serial_sequence('member','member_id'),         (SELECT max(member_id)  FROM member)) \gset
SELECT setval(pg_get_serial_sequence('branch','branch_id'),         (SELECT max(branch_id)  FROM branch)) \gset
SELECT setval(pg_get_serial_sequence('event','event_id'),           (SELECT max(event_id)   FROM event)) \gset
SELECT setval(pg_get_serial_sequence('project_cycle','project_id'), (SELECT max(project_id) FROM project_cycle)) \gset
INSERT INTO task (title,due_date,priority,status,assigned_by,assigned_to) VALUES
 ('Book room for hackathon','2027-01-05','High','To Do',1,2),
 ('Write project specs',NULL,'Medium','In Progress',3,3);
INSERT INTO document (title,document_type,link,academic_year,uploaded_by) VALUES
 ('Fall Kickoff minutes','Minutes','https://drive.example.com/minutes-1','2026-2027',2);

DO $$ BEGIN RAISE NOTICE 'PASS valid sample data loaded'; END $$;
SELECT 'PASS current_board view returns ' || count(*) || ' rows' FROM current_board;

-- ---------- negative tests: each statement must be rejected ----------
CREATE TEMP TABLE neg(name TEXT, stmt TEXT);
INSERT INTO neg VALUES
 ('duplicate email (case-insensitive)', $q$INSERT INTO member(first_name,last_name,email) VALUES ('X','Y','PNAIR@ucr.edu')$q$),
 ('bad email format',            $q$INSERT INTO member(first_name,last_name,email) VALUES ('X','Y','not-an-email')$q$),
 ('bad member status',           $q$INSERT INTO member(first_name,last_name,email,status) VALUES ('X','Y','x@ucr.edu','Banned')$q$),
 ('term_end before term_start',  $q$INSERT INTO board_member VALUES (7,'Secretary','2026-06-01','2026-01-01')$q$),
 ('second President row',        $q$UPDATE board_member SET position_title='President' WHERE member_id=8; INSERT INTO president VALUES (8)$q$),
 ('duplicate branch name',       $q$INSERT INTO branch(name,lead_id) VALUES ('Events',8)$q$),
 ('board member leads 2 branches',$q$INSERT INTO branch(name,lead_id) VALUES ('Outreach',2)$q$),
 ('non-board member leads branch',$q$INSERT INTO branch(name,lead_id) VALUES ('Outreach',5)$q$),
 ('branch with no lead',         $q$INSERT INTO branch(name,lead_id) VALUES ('Outreach',NULL)$q$),
 ('branch led by President',     $q$UPDATE branch SET lead_id = 1 WHERE branch_id = 1$q$),
 ('branch led by ex-board member',$q$INSERT INTO branch(name,lead_id) VALUES ('Finance',6)$q$),
 ('event ends before it starts', $q$INSERT INTO event(title,event_type,academic_term,location,start_time,end_time,runner_id) VALUES ('X','Social','Fall 2026','HUB','2026-11-01 18:00','2026-11-01 17:00',2)$q$),
 ('bad event_type',              $q$INSERT INTO event(title,event_type,academic_term,location,start_time,end_time,runner_id) VALUES ('X','Party','Fall 2026','HUB','2026-11-01 18:00','2026-11-01 19:00',2)$q$),
 ('bad academic_term',           $q$INSERT INTO event(title,event_type,academic_term,location,start_time,end_time,runner_id) VALUES ('X','Social','F26','HUB','2026-11-01 18:00','2026-11-01 19:00',2)$q$),
 ('event with no runner',        $q$INSERT INTO event(title,event_type,academic_term,location,start_time,end_time,runner_id) VALUES ('X','Social','Fall 2026','HUB','2026-11-01 18:00','2026-11-01 19:00',NULL)$q$),
 ('runner whose term had ended', $q$INSERT INTO event(title,event_type,academic_term,location,start_time,end_time,runner_id) VALUES ('X','Social','Fall 2026','HUB','2026-11-01 18:00','2026-11-01 19:00',6)$q$),
 ('runner who is not on board',  $q$INSERT INTO event(title,event_type,academic_term,location,start_time,end_time,runner_id) VALUES ('X','Social','Fall 2026','HUB','2026-11-01 18:00','2026-11-01 19:00',5)$q$),
 ('duplicate check-in',          $q$INSERT INTO attends VALUES (4,1,'2026-10-01 18:20')$q$),
 ('check-in to future event',    $q$INSERT INTO attends VALUES (4,3,'2027-01-20 09:10')$q$),
 ('check-in before event start', $q$INSERT INTO attends VALUES (7,1,'2026-10-01 17:00')$q$),
 ('Alumni checks in',            $q$INSERT INTO attends VALUES (6,2,'2026-10-15 18:05')$q$),
 ('Alumni joins branch',         $q$INSERT INTO belongs_to VALUES (6,2)$q$),
 ('project end before start',    $q$INSERT INTO project_cycle(title,academic_term,start_date,end_date,max_members,manager_id) VALUES ('X','Fall 2026','2026-12-01','2026-11-01',3,4)$q$),
 ('max_members = 0',             $q$INSERT INTO project_cycle(title,academic_term,start_date,end_date,max_members,manager_id) VALUES ('X','Fall 2026','2026-11-01','2026-12-01',0,4)$q$),
 ('project with no manager',     $q$INSERT INTO project_cycle(title,academic_term,start_date,end_date,max_members,manager_id) VALUES ('X','Fall 2026','2026-11-01','2026-12-01',3,NULL)$q$),
 ('manager who is not a PM',     $q$INSERT INTO project_cycle(title,academic_term,start_date,end_date,max_members,manager_id) VALUES ('X','Fall 2026','2026-11-01','2026-12-01',3,5)$q$),
 ('President made a PM',         $q$INSERT INTO project_manager VALUES (1,'2026-11-01')$q$),
 ('PM made President',           $q$UPDATE board_member SET position_title='President' WHERE member_id=3; UPDATE president SET member_id = 3$q$),
 ('join a full project',         $q$INSERT INTO participates_in VALUES (7,1)$q$),
 ('join a Completed project',    $q$INSERT INTO participates_in VALUES (7,3)$q$),
 ('Alumni joins project',        $q$INSERT INTO participates_in VALUES (6,2)$q$),
 ('lower max_members below count',$q$UPDATE project_cycle SET max_members = 1 WHERE project_id = 1$q$),
 ('task by non-board member',    $q$INSERT INTO task(title,assigned_by,assigned_to) VALUES ('X',5,2)$q$),
 ('task to ex-board member',     $q$INSERT INTO task(title,due_date,assigned_by,assigned_to) VALUES ('X','2026-12-01',1,6)$q$),
 ('bad task status',             $q$INSERT INTO task(title,status,assigned_by,assigned_to) VALUES ('X','Blocked',1,2)$q$),
 ('bad document type',           $q$INSERT INTO document(title,document_type,link,academic_year,uploaded_by) VALUES ('X','Memo','https://a.b/c','2026-2027',1)$q$),
 ('bad academic_year',           $q$INSERT INTO document(title,document_type,link,academic_year,uploaded_by) VALUES ('X','Report','https://a.b/c','2026-2028',1)$q$),
 ('duplicate document link',     $q$INSERT INTO document(title,document_type,link,academic_year,uploaded_by) VALUES ('X','Report','https://drive.example.com/minutes-1','2026-2027',1)$q$),
 ('ending the President''s term', $q$UPDATE board_member SET term_end = '2026-07-01' WHERE member_id = 1$q$),
 ('delete member with history',  $q$DELETE FROM member WHERE member_id = 5$q$),
 ('delete event with attendance',$q$DELETE FROM event WHERE event_id = 1$q$);

DO $$
DECLARE r RECORD;
BEGIN
  FOR r IN SELECT * FROM neg LOOP
    BEGIN
      EXECUTE r.stmt;
      RAISE NOTICE 'FAIL (accepted): %', r.name;
    EXCEPTION WHEN OTHERS THEN
      RAISE NOTICE 'PASS rejected: % -> %', r.name, SQLERRM;
    END;
  END LOOP;
END $$;

-- ---------- positive rule tests ----------
-- Self-assigned task is allowed.
INSERT INTO task(title,assigned_by,assigned_to) VALUES ('Self task',2,2);
-- Presidency handover in one transaction: new board member, then UPDATE the single row.
INSERT INTO board_member VALUES (7,'President','2026-11-01',NULL);
UPDATE president SET member_id = 7;
UPDATE board_member SET position_title = 'Past President', term_end = CURRENT_DATE - 1 WHERE member_id = 1;
SELECT CASE WHEN (SELECT member_id FROM president) = 7
            THEN 'PASS presidency handed over' ELSE 'FAIL handover' END;
-- Removing the last President is caught at commit (deferred check).
SAVEPOINT s;
DELETE FROM president;
DO $$ BEGIN
  SET CONSTRAINTS president_exactly_one IMMEDIATE;
  RAISE NOTICE 'FAIL (accepted): club left with no President';
EXCEPTION WHEN OTHERS THEN
  RAISE NOTICE 'PASS rejected: club left with no President -> %', SQLERRM;
END $$;
ROLLBACK TO SAVEPOINT s;

ROLLBACK;
