-- V2 foundation: provision persistent school platform workspaces.
CREATE TABLE school_platforms (
    school_id UUID PRIMARY KEY REFERENCES schools(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE school_studios (
    school_id UUID NOT NULL REFERENCES school_platforms(school_id) ON DELETE CASCADE,
    stage VARCHAR(20) NOT NULL CHECK (stage IN ('primary','middle','secondary')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (school_id, stage)
);
CREATE TABLE school_libraries (
    school_id UUID PRIMARY KEY REFERENCES school_platforms(school_id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE TABLE school_external_platforms (
    school_id UUID PRIMARY KEY REFERENCES school_platforms(school_id) ON DELETE CASCADE,
    platform_url VARCHAR(500) NOT NULL,
    verification_status VARCHAR(30) NOT NULL DEFAULT 'pending_review'
        CHECK (verification_status IN ('pending_review','verified','rejected')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    registered_by UUID NOT NULL REFERENCES users(id)
);

CREATE FUNCTION provision_school_platform(p_school_id UUID, p_stage TEXT)
RETURNS VOID LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO school_platforms(school_id) VALUES (p_school_id) ON CONFLICT DO NOTHING;
    INSERT INTO school_libraries(school_id) VALUES (p_school_id) ON CONFLICT DO NOTHING;
    INSERT INTO school_studios(school_id, stage, enabled)
    VALUES (p_school_id, 'primary', p_stage IN ('basic','combined')),
           (p_school_id, 'middle', p_stage IN ('basic','combined')),
           (p_school_id, 'secondary', p_stage IN ('secondary','combined'))
    ON CONFLICT (school_id, stage) DO UPDATE SET enabled = EXCLUDED.enabled;
END;
$$;

DO $$
DECLARE s RECORD;
BEGIN
    FOR s IN SELECT id, education_stage FROM schools LOOP
        PERFORM provision_school_platform(s.id, s.education_stage);
    END LOOP;
END;
$$;

CREATE FUNCTION provision_school_platform_trigger()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    PERFORM provision_school_platform(NEW.id, NEW.education_stage);
    RETURN NEW;
END;
$$;
CREATE TRIGGER school_platform_provision
AFTER INSERT OR UPDATE OF education_stage ON schools
FOR EACH ROW EXECUTE FUNCTION provision_school_platform_trigger();
