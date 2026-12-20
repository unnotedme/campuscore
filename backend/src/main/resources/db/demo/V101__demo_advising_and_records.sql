-- Demo data for V3 features. Dates are relative to the day the database is created.

-- An academic advisor (password: password123) for the undergraduates
INSERT INTO app_user (id, email, password_hash, full_name, role, department) VALUES
 (11, 'lwong@campuscore.edu', '$2y$10$mVyATn7mXdLOY0xkbb2tfuGczZXw.77sWil1gJQKlPqoL54gkItyy', 'Dr. Linda Wong', 'ADVISOR', 'Academic Advising');
SELECT setval(pg_get_serial_sequence('app_user', 'id'), 11);
UPDATE student SET advisor_id = 11 WHERE id IN (1, 2, 3, 4, 5);

INSERT INTO advising_note (student_id, author_id, body, visible_to_student, created_at) VALUES
 (5, 11, 'Discussed probation plan: retake CS101, reduce load to 12 units, weekly tutoring.', TRUE,  now() - interval '20 days'),
 (5, 11, 'Student mentioned a part-time job of 25 h/week. Follow up on workload.',             FALSE, now() - interval '20 days'),
 (1, 11, 'On track for BSCS. Recommended CS301 next term.',                                    TRUE,  now() - interval '40 days');

-- Degree requirements ("choose N of these" groups)
INSERT INTO program_requirement (id, program_id, name, description, sort_order, min_courses, min_grade) VALUES
 (1, 1, 'Computer science core',      'All four core CS courses, grade C or better', 1, 4, 'C'),
 (2, 1, 'Calculus',                   'Calculus I',                                  2, 1, 'D'),
 (3, 1, 'Quantitative elective',      'One of Linear Algebra or Applied Statistics', 3, 1, 'D'),
 (4, 2, 'Mathematics core',           'Calculus, Linear Algebra and Statistics',     1, 3, 'C'),
 (5, 2, 'Programming',                'Introduction to Programming',                 2, 1, 'D'),
 (6, 3, 'Business core',              'Accounting and Analytics, grade B or better', 1, 2, 'B'),
 (7, 3, 'Quantitative methods',       'Applied Statistics',                          2, 1, 'C');
SELECT setval(pg_get_serial_sequence('program_requirement', 'id'), 7);
INSERT INTO program_requirement_course (requirement_id, course_id) VALUES
 (1, 1), (1, 2), (1, 3), (1, 4), (2, 5), (3, 6), (3, 7),
 (4, 5), (4, 6), (4, 7), (5, 1),
 (6, 8), (6, 9), (7, 7);

-- A future term, to plan into and to demonstrate term rollover
INSERT INTO term (id, code, name, start_date, end_date, enrollment_open, enrollment_close, drop_deadline) VALUES
 (3, '2027FA', 'Fall 2027', current_date + 240, current_date + 350, current_date + 180, current_date + 245, current_date + 255);
SELECT setval(pg_get_serial_sequence('term', 'id'), 3);

INSERT INTO academic_plan (student_id, status, updated_at) VALUES (1, 'SUBMITTED', now() - interval '2 days');
INSERT INTO academic_plan_item (student_id, term_id, course_id) VALUES (1, 3, 3), (1, 3, 4), (1, 3, 6);

-- Holds
INSERT INTO student_hold (student_id, hold_type, reason, blocks_enrollment, placed_by, placed_at) VALUES
 (6, 'DOCUMENTS', 'Official transcript from previous institution not received', TRUE, 1,  now() - interval '10 days'),
 (5, 'ADVISING',  'Meet your advisor before enrolling (academic probation)',     TRUE, 11, now() - interval '21 days');

-- Enrollment appointments: students with more units register first (all already open for this term)
INSERT INTO enrollment_appointment (term_id, min_units_earned, opens_at) VALUES
 (2, 0,  (current_date - 45)::timestamptz + interval '9 hours'),
 (2, 8,  (current_date - 47)::timestamptz + interval '9 hours'),
 (3, 0,  (current_date + 184)::timestamptz + interval '9 hours'),
 (3, 8,  (current_date + 182)::timestamptz + interval '9 hours'),
 (3, 30, (current_date + 180)::timestamptz + interval '9 hours');

-- Override requests waiting for a decision
INSERT INTO enrollment_override (student_id, section_id, override_type, reason, requested_at) VALUES
 (2, 7, 'PREREQUISITE', 'I completed a data structures course over the summer at another university.', now() - interval '1 day'),
 (4, 4, 'CAPACITY',     'CS201 is required for my program and I am first on the waitlist.',          now() - interval '2 days');

-- Gradebook categories for CS201-01
INSERT INTO grade_category (id, section_id, name, weight) VALUES (1, 4, 'Homework', 40), (2, 4, 'Exams', 60),
                                                                 (3, 8, 'Homework', 50), (4, 8, 'Quizzes', 50);
SELECT setval(pg_get_serial_sequence('grade_category', 'id'), 4);
UPDATE assignment SET category_id = 1 WHERE id IN (1, 2);
UPDATE assignment SET category_id = 2 WHERE id = 3;
UPDATE assignment SET category_id = 3 WHERE id = 4;
UPDATE assignment SET category_id = 4 WHERE id = 5;

-- Attendance for CS201-01 (Mondays and Wednesdays of the last three weeks)
INSERT INTO attendance_session (section_id, session_date)
SELECT 4, d::date FROM generate_series(current_date - 21, current_date - 1, interval '1 day') d
WHERE extract(isodow FROM d) IN (1, 3);
INSERT INTO attendance_record (session_id, student_id, status)
SELECT s.id, st.student_id,
       CASE WHEN st.student_id = 3 AND row_number() OVER (PARTITION BY st.student_id ORDER BY s.session_date) % 2 = 0 THEN 'ABSENT'
            WHEN st.student_id = 2 AND row_number() OVER (PARTITION BY st.student_id ORDER BY s.session_date) = 2 THEN 'LATE'
            ELSE 'PRESENT' END
FROM attendance_session s CROSS JOIN (VALUES (1), (2), (3)) AS st(student_id)
WHERE s.section_id = 4;

INSERT INTO announcement (section_id, author_id, title, body, created_at) VALUES
 (4, 2, 'Midterm review session', 'Optional review on Friday at 15:00 in ENG-204. Bring your questions on lists and complexity.', now() - interval '1 day'),
 (8, 3, 'Quiz 1 format',          'The quiz is online, 30 minutes, 10 questions. Calculators allowed.', now() - interval '3 days');

-- Anonymous course evaluations for last term
INSERT INTO evaluation_submission (section_id, student_id) VALUES (1, 1), (1, 2), (1, 3), (2, 1), (2, 3), (3, 3);
INSERT INTO evaluation_response (section_id, rating_course, rating_instructor, rating_workload, comment) VALUES
 (1, 5, 5, 3, 'Clear explanations and great lab exercises.'),
 (1, 4, 5, 4, 'Labs were long but useful.'),
 (1, 4, 4, 3, NULL),
 (2, 4, 4, 4, 'Weekly problem sets helped a lot.'),
 (2, 3, 4, 5, 'Too much homework for a 4-unit course.'),
 (3, 5, 4, 2, 'Very practical.');

-- A pending grade change from last term
INSERT INTO grade_change_request (enrollment_id, requested_by, old_grade, new_grade, reason, created_at)
SELECT e.id, 3, 'F', 'D', 'Final exam was mis-added; corrected total is 61%.', now() - interval '3 days'
FROM enrollment e WHERE e.student_id = 5 AND e.section_id = 2;

-- Tuition: rates per term, last term's tuition paid (except Emma), this term's assessed
INSERT INTO tuition_rate (term_id, degree_level, per_unit, flat_fee, due_date) VALUES
 (1, 'UNDERGRADUATE', 350, 150, current_date - 130), (1, 'GRADUATE', 600, 200, current_date - 130),
 (2, 'UNDERGRADUATE', 360, 150, current_date + 20),  (2, 'GRADUATE', 620, 200, current_date + 20),
 (3, 'UNDERGRADUATE', 370, 160, current_date + 230), (3, 'GRADUATE', 640, 210, current_date + 230);

INSERT INTO account_entry (student_id, term_id, kind, description, amount, due_date, created_by, created_at)
SELECT e.student_id, s.term_id, 'TUITION', 'Tuition ' || t.code || ' (' || sum(c.units) || ' units)',
       sum(c.units) * r.per_unit + r.flat_fee, r.due_date, 1, t.start_date::timestamptz
FROM enrollment e
JOIN class_section s ON s.id = e.section_id
JOIN course c ON c.id = s.course_id
JOIN term t ON t.id = s.term_id
JOIN student st ON st.id = e.student_id
JOIN academic_program p ON p.id = st.program_id
JOIN tuition_rate r ON r.term_id = s.term_id AND r.degree_level = p.degree_level
WHERE e.status IN ('ENROLLED', 'COMPLETED')
GROUP BY e.student_id, s.term_id, t.code, t.start_date, r.per_unit, r.flat_fee, r.due_date;

INSERT INTO account_entry (student_id, term_id, kind, description, amount, created_by, created_at)
SELECT a.student_id, a.term_id, 'PAYMENT', 'Payment received, thank you', -a.amount, 1, now() - interval '135 days'
FROM account_entry a WHERE a.term_id = 1 AND a.kind = 'TUITION' AND a.student_id <> 5;
INSERT INTO account_entry (student_id, term_id, kind, description, amount, created_by, created_at) VALUES
 (5, 1, 'PAYMENT', 'Partial payment', -1000, 1, now() - interval '125 days'),
 (1, NULL, 'FEE', 'Library late fee', 12.50, 1, now() - interval '9 days');

-- Rows above were inserted with explicit ids: move the sequences past them
SELECT setval(pg_get_serial_sequence('term', 'id'),                (SELECT max(id) FROM term));
SELECT setval(pg_get_serial_sequence('program_requirement', 'id'), (SELECT max(id) FROM program_requirement));
SELECT setval(pg_get_serial_sequence('grade_category', 'id'),      (SELECT max(id) FROM grade_category));
