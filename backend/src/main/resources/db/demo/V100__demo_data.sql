-- Demo data (loaded by the default profile, not by `prod`). Dates are relative to the
-- day the migration runs so the demo always has an open enrollment window, a term in
-- session and deadlines in the coming days. All demo passwords: password123

INSERT INTO app_user (id, email, password_hash, full_name, role, department) VALUES
 (1,  'admin@campuscore.edu',  '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Registrar Office',  'ADMIN',     'Registrar'),
 (2,  'mchen@campuscore.edu',  '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Dr. Maya Chen',     'PROFESSOR', 'Computer Science'),
 (3,  'rortiz@campuscore.edu', '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Dr. Rafael Ortiz',  'PROFESSOR', 'Mathematics'),
 (4,  'pnair@campuscore.edu',  '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Dr. Priya Nair',    'PROFESSOR', 'Business'),
 (5,  'ana@campuscore.edu',    '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Ana Lopez',         'STUDENT',   NULL),
 (6,  'ben@campuscore.edu',    '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Ben Carter',        'STUDENT',   NULL),
 (7,  'chloe@campuscore.edu',  '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Chloe Kim',         'STUDENT',   NULL),
 (8,  'david@campuscore.edu',  '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'David Osei',        'STUDENT',   NULL),
 (9,  'emma@campuscore.edu',   '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Emma Rossi',        'STUDENT',   NULL),
 (10, 'farid@campuscore.edu',  '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Farid Haddad',      'STUDENT',   NULL);

INSERT INTO academic_program (id, code, name, degree_level, required_units) VALUES
 (1, 'BSCS',   'B.S. Computer Science',          'UNDERGRADUATE', 120),
 (2, 'BSMATH', 'B.S. Mathematics',               'UNDERGRADUATE', 120),
 (3, 'MBA',    'Master of Business Administration', 'GRADUATE',    48);

INSERT INTO course (id, code, title, description, department, units) VALUES
 (1, 'CS101',   'Introduction to Programming', 'Variables, control flow, functions and basic data structures in Java.', 'Computer Science', 4),
 (2, 'CS201',   'Data Structures',             'Lists, stacks, queues, trees, hashing and algorithm analysis.',        'Computer Science', 4),
 (3, 'CS301',   'Database Systems',            'Relational model, SQL, normalization, transactions and indexing.',     'Computer Science', 4),
 (4, 'CS310',   'Software Engineering',        'Requirements, design, testing and team process.',                      'Computer Science', 4),
 (5, 'MATH101', 'Calculus I',                  'Limits, derivatives and an introduction to integrals.',                'Mathematics',      4),
 (6, 'MATH201', 'Linear Algebra',              'Vectors, matrices, linear transformations, eigenvalues.',              'Mathematics',      3),
 (7, 'STAT200', 'Applied Statistics',          'Descriptive statistics, probability, inference and regression.',       'Mathematics',      3),
 (8, 'BUS500',  'Managerial Accounting',       'Cost behaviour, budgeting and decision analysis.',                     'Business',         3),
 (9, 'BUS510',  'Business Analytics',          'Data-driven decision making with statistical models.',                 'Business',         3);

INSERT INTO course_prerequisite (course_id, prerequisite_id, min_grade) VALUES
 (2, 1, 'C'),   -- CS201 requires CS101 >= C
 (3, 2, 'C'),   -- CS301 requires CS201 >= C
 (4, 2, 'D'),   -- CS310 requires CS201
 (6, 5, 'C'),   -- MATH201 requires MATH101 >= C
 (9, 7, 'C');   -- BUS510 requires STAT200 >= C

INSERT INTO program_course (program_id, course_id, requirement_type) VALUES
 (1, 1, 'CORE'), (1, 2, 'CORE'), (1, 3, 'CORE'), (1, 4, 'CORE'), (1, 5, 'CORE'), (1, 7, 'ELECTIVE'), (1, 6, 'ELECTIVE'),
 (2, 5, 'CORE'), (2, 6, 'CORE'), (2, 7, 'CORE'), (2, 1, 'ELECTIVE'),
 (3, 8, 'CORE'), (3, 9, 'CORE'), (3, 7, 'ELECTIVE');

INSERT INTO term (id, code, name, start_date, end_date, enrollment_open, enrollment_close, drop_deadline) VALUES
 (1, '2026FA', 'Fall 2026',
     current_date - 150, current_date - 30, current_date - 200, current_date - 140, current_date - 120),
 (2, '2027SP', 'Spring 2027',
     current_date - 14,  current_date + 100, current_date - 45, current_date + 7,   current_date + 14);

INSERT INTO class_section (id, course_id, term_id, section_code, instructor_id, meeting_days, start_time, end_time, room, capacity, waitlist_capacity) VALUES
 -- previous term
 (1, 1, 1, '01', 2, 'MWF', '09:00', '09:50', 'ENG-101', 30, 5),
 (2, 5, 1, '01', 3, 'TR',  '10:00', '11:30', 'SCI-210', 30, 5),
 (3, 7, 1, '01', 3, 'MW',  '13:00', '14:15', 'SCI-114', 30, 5),
 -- current term
 (4, 2, 2, '01', 2, 'MW',  '09:00', '10:30', 'ENG-204', 3,  3),   -- deliberately tiny to demo waitlists
 (5, 1, 2, '01', 2, 'TR',  '10:00', '11:30', 'ENG-101', 30, 5),
 (6, 6, 2, '01', 3, 'MW',  '09:30', '10:45', 'SCI-210', 25, 5),   -- overlaps CS201-01 (ENR-07 demo)
 (7, 3, 2, '01', 2, 'TR',  '13:00', '14:30', 'ENG-310', 20, 5),
 (8, 7, 2, '01', 3, 'F',   '09:00', '12:00', 'SCI-114', 25, 5),
 (9, 9, 2, '01', 4, 'TR',  '18:00', '19:30', 'BUS-020', 20, 5),
 (10, 5, 2, '01', 3, 'MWF', '11:00', '11:50', 'SCI-101', 30, 5),
 (11, 8, 2, '01', 4, 'MW',  '18:00', '19:30', 'BUS-020', 20, 5);

INSERT INTO student (id, user_id, student_number, date_of_birth, phone, address, program_id, status, admitted_on) VALUES
 (1, 5,  'S1000001', '2005-03-14', '555-0101', '12 Elm St',      1, 'ACTIVE',    current_date - 220),
 (2, 6,  'S1000002', '2004-11-02', '555-0102', '8 Oak Ave',      1, 'ACTIVE',    current_date - 220),
 (3, 7,  'S1000003', '2005-07-21', '555-0103', '41 Pine Rd',     2, 'ACTIVE',    current_date - 220),
 (4, 8,  'S1000004', '2003-01-30', '555-0104', '3 Birch Ln',     1, 'ACTIVE',    current_date - 220),
 (5, 9,  'S1000005', '2004-05-09', '555-0105', '77 Cedar Ct',    1, 'PROBATION', current_date - 220),
 (6, 10, 'S1000006', '1998-09-17', '555-0106', '200 Harbor Way', 3, 'APPLICANT', NULL);

INSERT INTO student_status_history (student_id, from_status, to_status, reason, changed_by, changed_at) VALUES
 (1, 'APPLICANT', 'ACTIVE',    'Admitted', 1, now() - interval '220 days'),
 (2, 'APPLICANT', 'ACTIVE',    'Admitted', 1, now() - interval '220 days'),
 (3, 'APPLICANT', 'ACTIVE',    'Admitted', 1, now() - interval '220 days'),
 (4, 'APPLICANT', 'ACTIVE',    'Admitted', 1, now() - interval '220 days'),
 (5, 'APPLICANT', 'ACTIVE',    'Admitted', 1, now() - interval '220 days'),
 (5, 'ACTIVE',    'PROBATION', 'Cumulative GPA below threshold after Fall 2026', NULL, now() - interval '25 days'),
 (6, NULL,        'APPLICANT', 'Self-registration', 10, now() - interval '5 days');

-- Completed previous-term work (academic history).
INSERT INTO enrollment (student_id, section_id, status, grade, grade_posted_at, enrolled_at) VALUES
 (1, 1, 'COMPLETED', 'A',  now() - interval '28 days', now() - interval '180 days'),
 (1, 2, 'COMPLETED', 'B+', now() - interval '28 days', now() - interval '180 days'),
 (2, 1, 'COMPLETED', 'B',  now() - interval '28 days', now() - interval '180 days'),
 (2, 2, 'COMPLETED', 'A-', now() - interval '28 days', now() - interval '180 days'),
 (3, 1, 'COMPLETED', 'B-', now() - interval '28 days', now() - interval '180 days'),
 (3, 2, 'COMPLETED', 'A',  now() - interval '28 days', now() - interval '180 days'),
 (3, 3, 'COMPLETED', 'A',  now() - interval '28 days', now() - interval '180 days'),
 (4, 1, 'COMPLETED', 'C+', now() - interval '28 days', now() - interval '180 days'),
 (4, 2, 'COMPLETED', 'C',  now() - interval '28 days', now() - interval '180 days'),
 (5, 1, 'COMPLETED', 'D',  now() - interval '28 days', now() - interval '180 days'),
 (5, 2, 'COMPLETED', 'F',  now() - interval '28 days', now() - interval '180 days'),
 (5, 3, 'COMPLETED', 'C-', now() - interval '28 days', now() - interval '180 days');

-- Current-term enrollments. CS201-01 (capacity 3) is full and has a waitlist.
INSERT INTO enrollment (student_id, section_id, status, waitlist_position, enrolled_at) VALUES
 (1, 4,  'ENROLLED',   NULL, now() - interval '30 days'),
 (2, 4,  'ENROLLED',   NULL, now() - interval '29 days'),
 (3, 4,  'ENROLLED',   NULL, now() - interval '29 days'),
 (4, 4,  'WAITLISTED', 1,    now() - interval '27 days'),
 (1, 8,  'ENROLLED',   NULL, now() - interval '30 days'),
 (2, 8,  'ENROLLED',   NULL, now() - interval '29 days'),
 (3, 6,  'ENROLLED',   NULL, now() - interval '29 days'),
 (4, 8,  'ENROLLED',   NULL, now() - interval '27 days'),
 (5, 10, 'ENROLLED',   NULL, now() - interval '26 days');

INSERT INTO assignment (id, section_id, title, description, type, due_at, max_points, created_by, created_at) VALUES
 (1, 4,  'Big-O problem set',               'Analyse the running time of the 8 snippets in the handout.',     'HOMEWORK', date_trunc('hour', now()) - interval '3 days',             50,  2, now() - interval '12 days'),
 (2, 4,  'Linked list lab',                 'Implement a generic doubly linked list with iterator support.',   'HOMEWORK', date_trunc('hour', now()) + interval '2 days',             100, 2, now() - interval '5 days'),
 (3, 4,  'Midterm exam',                    'Covers lists, stacks, queues and complexity. Closed book.',       'EXAM',     date_trunc('day',  now()) + interval '12 days 9 hours',    100, 2, now() - interval '5 days'),
 (4, 8,  'Descriptive statistics worksheet','Compute mean, median, IQR and standard deviation for dataset A.', 'HOMEWORK', date_trunc('hour', now()) + interval '1 day 20 hours',     20,  3, now() - interval '6 days'),
 (5, 8,  'Quiz 1: probability',             'Online quiz, 30 minutes, opens on the due date.',                 'QUIZ',     date_trunc('day',  now()) + interval '5 days 9 hours',     10,  3, now() - interval '6 days'),
 (6, 6,  'Matrix operations',               'Exercises 1.1–1.6 from the notes.',                               'HOMEWORK', date_trunc('hour', now()) + interval '4 days',             30,  3, now() - interval '4 days'),
 (7, 10, 'Limits practice',                 'Problems 2.1–2.20.',                                              'HOMEWORK', date_trunc('hour', now()) + interval '3 days',             40,  3, now() - interval '4 days');

INSERT INTO submission (assignment_id, student_id, content, submitted_at, late, score, feedback, graded_at) VALUES
 (1, 1, 'Answers: O(n), O(n log n), O(1), O(n^2), O(log n), O(n), O(2^n), O(n)', now() - interval '4 days', FALSE, 46, 'Great work — check snippet 7 again.', now() - interval '1 day'),
 (1, 2, 'See attached reasoning for each snippet.',                              now() - interval '3 days 2 hours', FALSE, NULL, NULL, NULL),
 (1, 3, 'O(n), O(n log n), O(1), O(n^2), O(log n), O(n), O(n^2), O(n)',          now() - interval '2 days', TRUE, NULL, NULL, NULL);

INSERT INTO course_material (section_id, title, description, file_name, content_type, size_bytes, data, uploaded_by, uploaded_at) VALUES
 (4, 'Syllabus', 'Course policies, schedule and grading.', 'cs201-syllabus.txt', 'text/plain', 160,
  convert_to(E'CS201 Data Structures\nGrading: Homework 40%, Midterm 25%, Final 35%.\nOffice hours: Mon 14:00-16:00, ENG-330.\nLate work: -10% per day, max 3 days.\n', 'UTF8'), 2, now() - interval '20 days'),
 (4, 'Lecture 3 — Linked lists', 'Slides in plain text form.', 'lecture3-linked-lists.txt', 'text/plain', 120,
  convert_to(E'Singly vs doubly linked lists\nSentinel nodes\nIterator invalidation\nComplexity of insert/delete\n', 'UTF8'), 2, now() - interval '6 days'),
 (8, 'Syllabus', 'STAT200 course outline.', 'stat200-syllabus.txt', 'text/plain', 110,
  convert_to(E'STAT200 Applied Statistics\nWeekly worksheets 30%, Quizzes 20%, Project 20%, Final 30%.\n', 'UTF8'), 3, now() - interval '18 days');

INSERT INTO conversation (id, subject, section_id, created_at, updated_at) VALUES
 (1, 'Question about the linked list lab', 4, now() - interval '2 days', now() - interval '1 day');
INSERT INTO conversation_participant (conversation_id, user_id, last_read_at) VALUES
 (1, 5, now() - interval '2 days'), (1, 2, now() - interval '1 day');
INSERT INTO message (conversation_id, sender_id, body, sent_at) VALUES
 (1, 5, 'Hi Dr. Chen, should the iterator support remove() for the lab?', now() - interval '2 days'),
 (1, 2, 'Good question, Ana — yes, implement remove() and make it fail fast on concurrent modification.', now() - interval '1 day');

INSERT INTO calendar_event (owner_id, title, description, starts_at, ends_at) VALUES
 (5, 'CS201 study group', 'Library room 2B', date_trunc('day', now()) + interval '1 day 17 hours', date_trunc('day', now()) + interval '1 day 19 hours');

INSERT INTO notification (user_id, type, title, body, link, created_at) VALUES
 (5, 'SCORE_POSTED', 'Big-O problem set graded', 'You scored 46 / 50.', '/classes/4', now() - interval '1 day'),
 (5, 'NEW_MESSAGE',  'New message from Dr. Maya Chen', 'Good question, Ana — yes, implement remove()…', '/messages/1', now() - interval '1 day'),
 (8, 'WAITLISTED',   'Waitlisted for CS201-01', 'You are #1 on the waitlist.', '/enrollment', now() - interval '27 days');

-- Keep sequences ahead of the explicit ids used above.
SELECT setval(pg_get_serial_sequence('app_user', 'id'),         (SELECT max(id) FROM app_user));
SELECT setval(pg_get_serial_sequence('academic_program', 'id'), (SELECT max(id) FROM academic_program));
SELECT setval(pg_get_serial_sequence('course', 'id'),           (SELECT max(id) FROM course));
SELECT setval(pg_get_serial_sequence('term', 'id'),             (SELECT max(id) FROM term));
SELECT setval(pg_get_serial_sequence('class_section', 'id'),    (SELECT max(id) FROM class_section));
SELECT setval(pg_get_serial_sequence('student', 'id'),          (SELECT max(id) FROM student));
SELECT setval(pg_get_serial_sequence('assignment', 'id'),       (SELECT max(id) FROM assignment));
SELECT setval(pg_get_serial_sequence('conversation', 'id'),     (SELECT max(id) FROM conversation));
SELECT setval('student_number_seq', 1000007);
