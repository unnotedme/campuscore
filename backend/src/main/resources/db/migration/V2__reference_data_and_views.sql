-- Reference data that every installation needs, plus reporting views.

INSERT INTO grade_scale (letter, points, counts_in_gpa, passing, sort_order) VALUES
    ('A',  4.00, TRUE,  TRUE,  1), ('A-', 3.70, TRUE, TRUE, 2),
    ('B+', 3.30, TRUE,  TRUE,  3), ('B',  3.00, TRUE, TRUE, 4), ('B-', 2.70, TRUE, TRUE, 5),
    ('C+', 2.30, TRUE,  TRUE,  6), ('C',  2.00, TRUE, TRUE, 7), ('C-', 1.70, TRUE, TRUE, 8),
    ('D',  1.00, TRUE,  TRUE,  9), ('F',  0.00, TRUE, FALSE, 10),
    ('W',  0.00, FALSE, FALSE, 11),                 -- withdrawn after drop deadline (ENR-10)
    ('I',  0.00, FALSE, FALSE, 12);                 -- incomplete

INSERT INTO system_setting (setting_key, setting_value, value_type, description) VALUES
    ('MAX_UNITS_PER_TERM',      '18',   'INT',     'Maximum units a student may enroll in per term (ENR-08)'),
    ('PROBATION_MAX_UNITS',     '12',   'INT',     'Maximum units per term for students on probation (ENR-08)'),
    ('PROBATION_GPA_THRESHOLD', '2.00', 'DECIMAL', 'Cumulative GPA below which a student is placed on probation (STS-06)'),
    ('GRADUATION_MIN_GPA',      '2.00', 'DECIMAL', 'Minimum cumulative GPA to graduate (STS-05)'),
    ('REMINDER_HOURS_BEFORE',   '24',   'INT',     'Hours before a due date to send reminders (NTF-02)'),
    ('WAITLIST_AUTO_PROMOTE',   'true', 'BOOLEAN', 'Automatically promote waitlisted students when a seat frees up (ENR-11)');

-- RPT-01: live seat counts per section.
CREATE VIEW v_section_enrollment AS
SELECT cs.id                                                         AS section_id,
       cs.term_id,
       t.code                                                        AS term_code,
       c.code                                                        AS course_code,
       c.title                                                       AS course_title,
       cs.section_code,
       u.full_name                                                   AS instructor_name,
       cs.capacity,
       cs.waitlist_capacity,
       cs.status,
       COUNT(e.id) FILTER (WHERE e.status IN ('ENROLLED', 'COMPLETED')) AS enrolled_count,
       COUNT(e.id) FILTER (WHERE e.status = 'WAITLISTED')                AS waitlisted_count,
       ROUND(100.0 * COUNT(e.id) FILTER (WHERE e.status IN ('ENROLLED', 'COMPLETED')) / cs.capacity, 1) AS fill_pct
FROM class_section cs
         JOIN course c ON c.id = cs.course_id
         JOIN term t ON t.id = cs.term_id
         LEFT JOIN app_user u ON u.id = cs.instructor_id
         LEFT JOIN enrollment e ON e.section_id = cs.id
GROUP BY cs.id, t.code, c.code, c.title, u.full_name;

-- GRD-03: cumulative GPA and units per student.
CREATE VIEW v_student_gpa AS
SELECT s.id                                                                     AS student_id,
       COALESCE(SUM(c.units) FILTER (WHERE g.counts_in_gpa), 0)                 AS units_attempted,
       COALESCE(SUM(c.units) FILTER (WHERE g.passing), 0)                       AS units_earned,
       COALESCE(SUM(c.units * g.points) FILTER (WHERE g.counts_in_gpa), 0)      AS quality_points,
       CASE WHEN COALESCE(SUM(c.units) FILTER (WHERE g.counts_in_gpa), 0) = 0 THEN NULL
            ELSE ROUND(SUM(c.units * g.points) FILTER (WHERE g.counts_in_gpa)
                       / SUM(c.units) FILTER (WHERE g.counts_in_gpa), 2) END    AS gpa
FROM student s
         LEFT JOIN enrollment e ON e.student_id = s.id AND e.grade IS NOT NULL
         LEFT JOIN grade_scale g ON g.letter = e.grade
         LEFT JOIN class_section cs ON cs.id = e.section_id
         LEFT JOIN course c ON c.id = cs.course_id
GROUP BY s.id;
