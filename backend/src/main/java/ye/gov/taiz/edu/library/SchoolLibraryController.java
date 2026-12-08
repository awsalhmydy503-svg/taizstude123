package ye.gov.taiz.edu.library;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/school-library")
public class SchoolLibraryController {
    private static final int MAX_FILE = 5 * 1024 * 1024;
    private static final long MAX_LIBRARY = 100L * 1024 * 1024;
    private final JdbcTemplate db;
    private final AuditLogService audit;
    @org.springframework.beans.factory.annotation.Value("${taiz.security.library-transaction-scope:false}")
    private boolean transactionScope;
    @org.springframework.beans.factory.annotation.Value("${taiz.security.scoped-runtime-roles:false}")
    private boolean scopedRuntimeRoles;

    private void installScope(TaizUserPrincipal p) {
        if (!transactionScope && !scopedRuntimeRoles) return;
        var auth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if(p==null || p.userId()==null || p.tenantId()==null || p.roleCode()==null || auth==null || !auth.isAuthenticated() || !p.equals(auth.getPrincipal()))
            throw new TenantAccessException("نطاق المصادقة غير صالح");
        var source=java.util.Objects.requireNonNull(db.getDataSource());
        if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Library scope requires a transaction");
        db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) connection -> {
            var target=org.springframework.jdbc.datasource.DataSourceUtils.getTargetConnection(connection);
            if(connection.getAutoCommit() || !org.springframework.jdbc.datasource.DataSourceUtils.isConnectionTransactional(target,source))
                throw new IllegalStateException("Library scope requires the bound database connection");
            db.queryForObject("""
                SELECT set_config('app.login_lookup_username','',true),
                       set_config('app.current_user_id',?,true),set_config('app.current_tenant_id',?,true),
                       set_config('app.current_role',?,true),set_config('app.current_district_id',?,true),set_config('app.current_school_id',?,true)
                """,(rs,n)->Boolean.TRUE,p.userId().toString(),p.tenantId().toString(),p.roleCode(),
                p.districtId()==null?"":p.districtId().toString(),p.schoolId()==null?"":p.schoolId().toString());
            return true;
        });
        if(scopedRuntimeRoles) ye.gov.taiz.edu.security.ScopedRuntimeRole.LIBRARY.activate(db);
    }

    public SchoolLibraryController(JdbcTemplate db, AuditLogService audit) {
        this.db = db;
        this.audit = audit;
    }

    private UUID school(TaizUserPrincipal p, boolean write) {
        installScope(p);
        if (p == null || p.schoolId() == null || p.tenantId() == null ||
                !(write ? "school_principal".equals(p.roleCode()) :
                   List.of("school_principal","lecturer","student").contains(p.roleCode())))
            throw new TenantAccessException("هذه المكتبة غير متاحة لحسابك");
        var rows = db.queryForList("""
            SELECT s.id FROM schools s JOIN school_libraries l ON l.school_id=s.id
            JOIN users u ON u.id=? AND u.school_id=s.id AND u.tenant_id=s.tenant_id
            WHERE s.id=? AND s.tenant_id=? AND s.status='active' AND u.account_status='active'
            """ + (write ? " FOR UPDATE OF l" : ""),p.userId(),p.schoolId(),p.tenantId());
        if (rows.isEmpty()) throw new TenantAccessException("المدرسة أو الحساب غير نشط أو خارج نطاق الصلاحية");
        return p.schoolId();
    }

    @GetMapping("/books")
    @PreAuthorize("hasAnyRole('SCHOOL_PRINCIPAL','LECTURER','STUDENT')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(@AuthenticationPrincipal TaizUserPrincipal p) {
        UUID sid=school(p,false);
        return db.queryForList("""
            SELECT id,title_ar,subject_ar,grade_code,semester,octet_length(pdf_data) AS size_bytes,created_at
            FROM school_library_books WHERE school_id=? ORDER BY grade_code,semester,title_ar,id
            """,sid);
    }

    @PostMapping(value="/books", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public ResponseEntity<Map<String,Object>> upload(@AuthenticationPrincipal TaizUserPrincipal p,
            @RequestParam String title, @RequestParam String subject, @RequestParam String grade,
            @RequestParam int semester, @RequestParam MultipartFile file) throws IOException {
        UUID sid=school(p,true);
        title=title.trim(); subject=subject.trim();
        if (title.isEmpty() || title.length()>250 || subject.isEmpty() || subject.length()>150 ||
                !grade.matches("G(0[1-9]|1[0-2])") || (semester!=1 && semester!=2))
            throw new IllegalArgumentException("تحقق من عنوان الكتاب والمادة والصف والفصل الدراسي");
        int number=Integer.parseInt(grade.substring(1));
        String stage=number<=6?"primary":number<=9?"middle":"secondary";
        Boolean enabled=db.queryForObject("SELECT EXISTS(SELECT 1 FROM school_studios WHERE school_id=? AND stage=? AND enabled)",Boolean.class,sid,stage);
        if (!Boolean.TRUE.equals(enabled)) throw new IllegalArgumentException("الصف غير متاح في هذه المدرسة");
        if (file.getSize()<5 || file.getSize()>MAX_FILE || !"application/pdf".equalsIgnoreCase(file.getContentType()))
            throw new IllegalArgumentException("يجب اختيار ملف PDF لا يتجاوز 5 ميجابايت");
        byte[] bytes=file.getBytes();
        if (bytes.length<5 || bytes.length>MAX_FILE || bytes[0]!='%' || bytes[1]!='P' || bytes[2]!='D' || bytes[3]!='F' || bytes[4]!='-')
            throw new IllegalArgumentException("الملف ليس PDF صالحاً من حيث الترويسة");
        Long used=db.queryForObject("SELECT COALESCE(SUM(octet_length(pdf_data)),0) FROM school_library_books WHERE school_id=?",Long.class,sid);
        if (used==null || used+bytes.length>MAX_LIBRARY)
            throw new IllegalArgumentException("بلغت المكتبة الحد التجريبي للتخزين (100 ميجابايت)");
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO school_library_books(id,school_id,title_ar,subject_ar,grade_code,semester,pdf_data,created_by) VALUES (?,?,?,?,?,?,?,?)",
                id,sid,title,subject,grade,semester,bytes,p.userId());
        audit.log(p.userId(),p.tenantId(),sid,"LIBRARY_BOOK_CREATED","school_library_books",id,"{}",null);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id",id,"message_ar","تم حفظ الكتاب في مكتبة المدرسة"));
    }

    @GetMapping("/books/{id}/download")
    @PreAuthorize("hasAnyRole('SCHOOL_PRINCIPAL','LECTURER','STUDENT')")
    @Transactional(readOnly=true)
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal TaizUserPrincipal p,@PathVariable UUID id) {
        UUID sid=school(p,false);
        var rows=db.query("SELECT pdf_data FROM school_library_books WHERE school_id=? AND id=?",(rs,i)->rs.getBytes(1),sid,id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"الكتاب غير متاح");
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"book-"+id+".pdf\"")
                .header("X-Content-Type-Options","nosniff")
                .cacheControl(CacheControl.noStore()).body(rows.getFirst());
    }

    @DeleteMapping("/books/{id}")
    @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
    @Transactional
    public Map<String,Object> remove(@AuthenticationPrincipal TaizUserPrincipal p,@PathVariable UUID id) {
        UUID sid=school(p,true);
        if (db.update("DELETE FROM school_library_books WHERE school_id=? AND id=?",sid,id)!=1)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"الكتاب غير متاح");
        audit.log(p.userId(),p.tenantId(),sid,"LIBRARY_BOOK_DELETED","school_library_books",id,"{}",null);
        return Map.of("message_ar","تم حذف الكتاب من المكتبة");
    }
}
