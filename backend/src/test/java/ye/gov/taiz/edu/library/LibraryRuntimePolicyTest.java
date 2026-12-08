package ye.gov.taiz.edu.library;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
class LibraryRuntimePolicyTest {
    @Container static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17-alpine");

    @Test void restrictedLibraryLoginSupportsBooksAndRejectsOtherSchools() {
        var owner=new DriverManagerDataSource(postgres.getJdbcUrl(),postgres.getUsername(),postgres.getPassword());
        Flyway.configure().dataSource(owner).schemas("taiz_app").defaultSchema("taiz_app").load().migrate();
        String url=postgres.getJdbcUrl()+(postgres.getJdbcUrl().contains("?")?"&":"?")+"currentSchema=taiz_app";
        var db=new JdbcTemplate(new DriverManagerDataSource(url,postgres.getUsername(),postgres.getPassword()));
        UUID tenant=UUID.randomUUID(),district=UUID.randomUUID(),school=UUID.randomUUID(),other=UUID.randomUUID(),user=UUID.randomUUID(),otherUser=UUID.randomUUID(),otherBook=UUID.randomUUID();
        db.update("INSERT INTO tenants(id,code,name_ar) VALUES (?,?,?)",tenant,"T-"+tenant.toString().substring(0,8),"Fixture");
        db.update("INSERT INTO districts(id,tenant_id,code,name_ar) VALUES (?,?,?,?)",district,tenant,"D-"+district.toString().substring(0,8),"Fixture");
        for(UUID id:List.of(school,other))
            db.update("INSERT INTO schools(id,tenant_id,district_id,ministry_code,name_ar,school_type,education_stage,status) VALUES (?,?,?,?,?,'public','combined','active')",id,tenant,district,"S-"+id,"Fixture");
        for(UUID id:List.of(user,otherUser))
            db.update("INSERT INTO users(id,tenant_id,district_id,school_id,username,full_name_ar,password_hash,account_status) VALUES (?,?,?,?,?,'Fixture','!LOCKED-NO-CREDENTIAL!','active')",id,tenant,district,id.equals(user)?school:other,"fixture."+id);
        byte[] pdf="%PDF-1.4 fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        db.update("INSERT INTO school_library_books(id,school_id,title_ar,subject_ar,grade_code,semester,pdf_data,created_by) VALUES (?,?,'Fixture','Math','G01',1,?,?)",otherBook,other,pdf,otherUser);
        String password=UUID.randomUUID().toString()+UUID.randomUUID().toString();
        db.execute("CREATE ROLE taiz_library_runtime LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD '"+password+"'");
        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
            new org.springframework.core.io.ClassPathResource("supabase/library-runtime-policy.sql")).execute(db.getDataSource());
        var source=new DriverManagerDataSource(url,"taiz_library_runtime",password);
        var runtime=new JdbcTemplate(source);
        var tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        var ctl=new SchoolLibraryController(runtime,mock(AuditLogService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(ctl,"transactionScope",true);
        var principal=new TaizUserPrincipal(user,"fixture."+user,"Fixture","school_principal",tenant,district,school);
        var student=new TaizUserPrincipal(user,"fixture."+user,"Fixture","student",tenant,district,school);
        assertEquals("taiz_library_runtime",runtime.queryForObject("SELECT session_user",String.class));
        assertFalse(runtime.queryForObject("SELECT has_column_privilege(current_user,'taiz_app.users','password_hash','SELECT')",Boolean.class));
        assertEquals(0,runtime.queryForObject("SELECT count(id)::int FROM school_library_books",Integer.class));
        try {
            assertThrows(TenantAccessException.class,()->ctl.list(principal));
            authenticate(principal);
            assertThrows(IllegalStateException.class,()->ctl.list(principal));
            UUID book=tx.execute(status->{
                try{return (UUID)ctl.upload(principal,"Book","Math","G01",1,new MockMultipartFile("file","fixture.pdf","application/pdf",pdf)).getBody().get("id");}
                catch(java.io.IOException e){throw new IllegalStateException(e);}
            });
            assertNotNull(book);
            assertEquals(1,tx.execute(status->ctl.list(principal)).size());
            assertArrayEquals(pdf,tx.execute(status->ctl.download(principal,book)).getBody());
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->tx.execute(status->ctl.download(principal,otherBook)));
            tx.executeWithoutResult(status->{
                ctl.list(principal);
                assertEquals(0,runtime.update("DELETE FROM school_library_books WHERE id=?",otherBook));
                assertEquals(1,runtime.update("""
                    INSERT INTO audit_logs(actor_user_id,tenant_id,school_id,action_code,target_table,target_id,new_values,ip_address)
                    VALUES(?,?,?,'LIBRARY_BOOK_CREATED','school_library_books',?,'{}'::jsonb,'127.0.0.1'::inet)
                    """,user,tenant,school,book));
            });
            assertThrows(org.springframework.dao.DataAccessException.class,()->tx.execute(status->{
                ctl.list(principal);
                return runtime.update("UPDATE school_libraries SET created_at=NOW() WHERE school_id=?",school);
            }));
            authenticate(student);
            assertArrayEquals(pdf,tx.execute(status->ctl.download(student,book)).getBody());
            assertThrows(TenantAccessException.class,()->tx.execute(status->ctl.remove(student,book)));
            tx.executeWithoutResult(status->{
                ctl.list(student);
                assertEquals(0,runtime.update("DELETE FROM school_library_books WHERE id=?",book));
            });
            authenticate(principal);
            tx.execute(status->ctl.remove(principal,book));
            assertEquals(0,db.queryForObject("SELECT count(*)::int FROM school_library_books WHERE id=?",Integer.class,book));
            assertEquals(1,db.queryForObject("SELECT count(*)::int FROM school_library_books WHERE id=?",Integer.class,otherBook));
        } finally { SecurityContextHolder.clearContext(); }
        assertEquals(0,runtime.queryForObject("SELECT count(id)::int FROM school_library_books",Integer.class));
        db.execute("ALTER ROLE taiz_library_runtime NOLOGIN");
        var routed=new SchoolLibraryController(db,mock(AuditLogService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(routed,"scopedRuntimeRoles",true);
        var routedTx=new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource()));
        try{
            authenticate(principal);
            UUID routedBook=routedTx.execute(s->{
                try{return (UUID)routed.upload(principal,"Routed book","Math","G01",1,new MockMultipartFile("file","fixture.pdf","application/pdf",pdf)).getBody().get("id");}
                catch(java.io.IOException e){throw new IllegalStateException(e);}
            });
            routedTx.executeWithoutResult(s->{
                assertEquals(1,routed.list(principal).size());
                assertEquals("taiz_library_runtime",db.queryForObject("SELECT current_user",String.class));
            });
            assertThrows(org.springframework.web.server.ResponseStatusException.class,()->routedTx.execute(s->routed.download(principal,otherBook)));
            routedTx.execute(s->routed.remove(principal,routedBook));
            assertEquals(postgres.getUsername(),db.queryForObject("SELECT current_user",String.class));
        }finally{SecurityContextHolder.clearContext();}
    }

    private static void authenticate(TaizUserPrincipal p) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(p,null,List.of()));
    }
}
