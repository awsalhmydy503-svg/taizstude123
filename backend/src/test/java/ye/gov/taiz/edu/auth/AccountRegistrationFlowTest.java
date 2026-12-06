package ye.gov.taiz.edu.auth;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.io.ByteArrayOutputStream;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class AccountRegistrationFlowTest {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:16-alpine");
    @Test void applicationImportReviewTrackingAndScopeIsolation() throws Exception{
        var ds=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(ds).load().migrate();
        var db=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        var school=db.queryForList("""
            SELECT s.id,s.tenant_id,s.district_id FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id
              JOIN tenants t ON t.id=s.tenant_id
            WHERE s.status='active' AND d.is_active AND t.is_active
              AND EXISTS(SELECT 1 FROM users u WHERE u.tenant_id=s.tenant_id)
            LIMIT 1
            """).getFirst();
        UUID tenant=(UUID)school.get("tenant_id"),schoolId=(UUID)school.get("id"),district=(UUID)school.get("district_id");
        UUID actor=db.queryForObject("SELECT id FROM users WHERE tenant_id=? LIMIT 1",UUID.class,tenant);
        var admin=new TaizUserPrincipal(actor,"synthetic.reviewer","مراجع اصطناعي","school_principal",tenant,district,schoolId);
        var active=mock(ActiveRoleService.class);when(active.isActive(admin)).thenReturn(true);
        var audit=mock(AuditLogService.class);
        var limiter=mock(LoginRateLimiter.class);when(limiter.admitRegistration(anyString(),anyString())).thenReturn(LoginRateLimiter.Decision.ALLOWED);
        var roster=new AccountRosterController(db,active,audit);
        var controller=new AccountRegistrationController(db,roster,audit,limiter);
        var http=new MockHttpServletRequest();
        String username="synthetic."+UUID.randomUUID();
        String name="أحمد  علي";
        var application=new AccountRegistrationController.Application("student",schoolId,username,name);
        int usersBefore=db.queryForObject("SELECT COUNT(*) FROM users",Integer.class);
        var receipt=tx.execute(s->controller.submit(application,http));
        assertEquals(201,receipt.getStatusCode().value());
        String code=(String)receipt.getBody().get("tracking_code");
        assertEquals(64,code.length());
        assertFalse(db.queryForObject("SELECT EXISTS(SELECT 1 FROM account_registration_requests WHERE tracking_hash=?)",Boolean.class,code));
        assertEquals("pending",controller.track(new AccountRegistrationController.Tracking(code),http).getBody().get("request_status"));
        assertEquals(404,controller.track(new AccountRegistrationController.Tracking("0".repeat(64)),http).getStatusCode().value());
        var rows=(List<?>)controller.requests(admin,"student",schoolId,0,"pending").get("rows");
        var row=(Map<?,?>)rows.getFirst();
        UUID requestId=(UUID)row.get("id");
        assertEquals("unlinked",row.get("match_status"));
        assertThrows(TenantAccessException.class,()->controller.requests(admin,"student",UUID.randomUUID(),0,"pending"));
        byte[] file;
        try(var book=new XSSFWorkbook();var out=new ByteArrayOutputStream()){
            var sheet=book.createSheet();var header=sheet.createRow(0);
            header.createCell(0).setCellValue("اسم المستخدم");header.createCell(1).setCellValue("الاسم الكامل");
            var person=sheet.createRow(1);person.createCell(0).setCellValue(username);person.createCell(1).setCellValue("احمد علي");
            book.write(out);file=out.toByteArray();
        }
        var imported=tx.execute(s->roster.upload(admin,"student",schoolId,false,new MockMultipartFile("file",file)));
        assertEquals(1,imported.get("inserted"));
        var duplicate=tx.execute(s->roster.upload(admin,"student",schoolId,false,new MockMultipartFile("file",file)));
        assertEquals(0,duplicate.get("inserted"));
        assertEquals(2,((List<?>)roster.importHistory(admin,"student",schoolId,0).get("rows")).size());
        var approved=new AccountRegistrationController.Decision(requestId,"approved","synthetic-reference",true);
        var unverified=new AccountRegistrationController.Decision(requestId,"approved","synthetic-reference",false);
        assertThrows(IllegalArgumentException.class,()->tx.execute(s->controller.review(admin,"student",schoolId,new AccountRegistrationController.ReviewBatch(List.of(unverified)))));
        assertEquals("pending",controller.track(new AccountRegistrationController.Tracking(code),http).getBody().get("request_status"));
        tx.execute(s->controller.review(admin,"student",schoolId,new AccountRegistrationController.ReviewBatch(List.of(approved))));
        var tracked=controller.track(new AccountRegistrationController.Tracking(code),http).getBody();
        assertEquals("approved",tracked.get("request_status"));
        assertEquals(Set.of("request_status","reviewed_at"),tracked.keySet());
        assertThrows(IllegalArgumentException.class,()->tx.execute(s->controller.review(admin,"student",schoolId,new AccountRegistrationController.ReviewBatch(List.of(approved)))));
        assertEquals(usersBefore,db.queryForObject("SELECT COUNT(*) FROM users",Integer.class));
        var cards=new EducationCardController(db,active);
        assertThrows(TenantAccessException.class,()->cards.card(admin));
        var learner=db.queryForList("""
            SELECT u.id,u.username,u.full_name_ar,u.tenant_id,u.district_id,u.school_id,st.student_number
            FROM students st JOIN users u ON u.id=st.user_id AND u.school_id=st.school_id AND u.account_status='active'
            JOIN schools sc ON sc.id=st.school_id AND sc.tenant_id=u.tenant_id AND sc.status='active'
            JOIN enrollments e ON e.student_id=st.id AND e.school_id=sc.id AND e.status='approved'
            JOIN academic_years ay ON ay.id=e.academic_year_id AND ay.tenant_id=sc.tenant_id AND ay.is_current
            WHERE st.enrollment_status='active' LIMIT 1
            """).getFirst();
        var learnerPrincipal=new TaizUserPrincipal((UUID)learner.get("id"),(String)learner.get("username"),(String)learner.get("full_name_ar"),"student",
            (UUID)learner.get("tenant_id"),(UUID)learner.get("district_id"),(UUID)learner.get("school_id"));
        when(active.isActive(learnerPrincipal)).thenReturn(true);
        var card=cards.card(learnerPrincipal).getBody();
        assertEquals(true,card.get("available"));
        assertEquals(learner.get("student_number"),card.get("education_number"));
        assertEquals(learner.get("full_name_ar"),card.get("full_name_ar"));
        when(limiter.admitRegistration(anyString(),eq("submit"))).thenReturn(LoginRateLimiter.Decision.LIMITED);
        assertEquals(429,controller.submit(application,http).getStatusCode().value());
    }
}
