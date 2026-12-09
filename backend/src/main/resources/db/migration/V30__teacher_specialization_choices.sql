-- Teacher's declared teaching preference is not an assignment or authorization.
CREATE TABLE teacher_specialization_choices (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 teacher_id uuid NOT NULL REFERENCES teachers(id) ON DELETE CASCADE,
 academic_year_id uuid NOT NULL REFERENCES academic_years(id) ON DELETE RESTRICT,
 grade_id uuid NOT NULL REFERENCES grades(id) ON DELETE RESTRICT,
 subject_id uuid REFERENCES subjects(id) ON DELETE RESTRICT,
 all_subjects boolean NOT NULL,
 declared_at timestamptz NOT NULL DEFAULT NOW(),
 CHECK (all_subjects = (subject_id IS NULL))
);
CREATE UNIQUE INDEX teacher_specialization_one_subject ON teacher_specialization_choices(teacher_id,academic_year_id,grade_id,subject_id) WHERE subject_id IS NOT NULL;
CREATE UNIQUE INDEX teacher_specialization_all ON teacher_specialization_choices(teacher_id,academic_year_id,grade_id) WHERE all_subjects;
