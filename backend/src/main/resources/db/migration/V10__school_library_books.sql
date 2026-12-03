-- Pilot storage for school-specific PDF textbooks; no public file URLs.
CREATE TABLE school_library_books (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    school_id UUID NOT NULL REFERENCES school_libraries(school_id) ON DELETE CASCADE,
    title_ar VARCHAR(250) NOT NULL CHECK (length(trim(title_ar)) > 0),
    subject_ar VARCHAR(150) NOT NULL CHECK (length(trim(subject_ar)) > 0),
    grade_code VARCHAR(3) NOT NULL CHECK (grade_code ~ '^G(0[1-9]|1[0-2])$'),
    semester SMALLINT NOT NULL CHECK (semester IN (1,2)),
    pdf_data BYTEA NOT NULL CHECK (octet_length(pdf_data) BETWEEN 5 AND 5242880),
    created_by UUID NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_school_library_catalog ON school_library_books(school_id,grade_code,semester,title_ar);
