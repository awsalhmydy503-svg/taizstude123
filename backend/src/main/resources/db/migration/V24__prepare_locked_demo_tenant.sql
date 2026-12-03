-- Prepare the original database for a synthetic demonstration tenant.
-- No credentials, active account, or access to actual student data are granted here.
DO $$
DECLARE
    demo_tenant uuid := gen_random_uuid();
    demo_district uuid := gen_random_uuid();
    demo_school uuid := gen_random_uuid();
    demo_user uuid := gen_random_uuid();
BEGIN
    IF current_database() <> 'taiz_elearning' THEN
        RETURN;
    END IF;
    IF EXISTS (SELECT 1 FROM users WHERE username = 'demo.taiz')
       OR EXISTS (SELECT 1 FROM tenants WHERE code = 'TAIZ-DEMO')
       OR EXISTS (SELECT 1 FROM districts WHERE code = 'TAIZ-DEMO-D')
       OR EXISTS (SELECT 1 FROM schools WHERE ministry_code = 'TAIZ-DEMO-S') THEN
        RAISE EXCEPTION 'Reserved demonstration identity already exists; refusing to overwrite';
    END IF;
    INSERT INTO tenants(id,code,name_ar,name_en,is_active)
    VALUES (demo_tenant,'TAIZ-DEMO','بيئة العرض التجريبي','Synthetic demo',false);
    INSERT INTO districts(id,tenant_id,code,name_ar,is_active)
    VALUES (demo_district,demo_tenant,'TAIZ-DEMO-D','مديرية العرض التجريبي',false);
    INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status)
    VALUES (demo_school,demo_tenant,demo_district,'TAIZ-DEMO-S','مدرسة العرض التجريبي','model','combined','suspended');
    INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,mfa_enabled,account_status)
    VALUES (demo_user,demo_tenant,demo_district,demo_school,'demo.taiz','مستخدم العرض التجريبي','!LOCKED-NO-CREDENTIAL!',false,'disabled');
    -- Privileges deliberately withheld until tenant isolation and MFA are verified.
END $$;
