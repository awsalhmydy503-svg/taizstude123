-- Apply only after Flyway V26 succeeds in private taiz_app.
-- Existing core role relies on EmergencyResponseController tenant/district checks.
-- No DELETE, TRUNCATE, API-facing grant, role login or owner change.
GRANT SELECT, INSERT, UPDATE ON taiz_app.emergency_response_cases TO taiz_application_core_runtime;
CREATE POLICY emergency_core_read ON taiz_app.emergency_response_cases FOR SELECT TO taiz_application_core_runtime USING (true);
CREATE POLICY emergency_core_create ON taiz_app.emergency_response_cases FOR INSERT TO taiz_application_core_runtime WITH CHECK (true);
CREATE POLICY emergency_core_update ON taiz_app.emergency_response_cases FOR UPDATE TO taiz_application_core_runtime USING (true) WITH CHECK (true);
