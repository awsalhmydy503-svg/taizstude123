ALTER TABLE enrollment_requests
  ADD COLUMN gender varchar(10) CHECK (gender IN ('male','female')),
  ADD COLUMN registration_password_hash text;
ALTER TABLE enrollment_requests
  ALTER COLUMN school_id DROP NOT NULL,
  ALTER COLUMN requested_grade_code DROP NOT NULL,
  ADD COLUMN requested_role varchar(60) NOT NULL DEFAULT 'student'
  CHECK(requested_role IN ('student','guardian','lecturer','school_principal','supervisor','governorate_admin'));
