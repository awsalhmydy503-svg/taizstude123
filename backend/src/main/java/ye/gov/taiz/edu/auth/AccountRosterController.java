package ye.gov.taiz.edu.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.io.IOException;
import java.util.*;

@RestController
@RequestMapping("/account-rosters")
@PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR','SCHOOL_PRINCIPAL')")
public class AccountRosterController {
    private final JdbcTemplate db;
    private final ActiveRoleService activeRoles;
    private final AuditLogService audit;
    private static final Set<String> SCHOOL_ROLES=Set.of("student","lecturer","guardian");
    private static final Set<String> DISTRICT_ROLES=Set.of("district_director","supervisor");
    private static final Set<String> OFFICE_ROLES=Set.of("governorate_admin","central_ops","exam_committee","noc_soc_engineer");
    public AccountRosterController(JdbcTemplate db,ActiveRoleService activeRoles,AuditLogService audit){
        this.db=db;this.activeRoles=activeRoles;this.audit=audit;
    }
    private void check(TaizUserPrincipal p){
        if(p==null||p.roleCode()==null||!Set.of("governorate_admin","central_ops","district_director","school_principal").contains(p.roleCode())||!activeRoles.isActive(p))
            throw new TenantAccessException("غير مخول بإدارة الكشوفات");
    }
    private Set<String> roles(TaizUserPrincipal p){
        if(!"governorate_admin".equals(p.roleCode()))return SCHOOL_ROLES;
        Set<String> result=new HashSet<>(SCHOOL_ROLES);result.add("school_principal");result.addAll(DISTRICT_ROLES);result.addAll(OFFICE_ROLES);return result;
    }
    private String scopeType(String role){
        if(SCHOOL_ROLES.contains(role)||"school_principal".equals(role))return "school";
        if(DISTRICT_ROLES.contains(role))return "district";
        if(OFFICE_ROLES.contains(role))return "governorate";
        throw new IllegalArgumentException("صفة غير معروفة");
    }
    String requireScope(TaizUserPrincipal p,String role,UUID id){
        check(p);if(id==null||role==null||!roles(p).contains(role))throw new TenantAccessException("الصفة غير مخولة");
        String type=scopeType(role);
        if("governorate".equals(type)){
            if(!id.equals(p.tenantId()))throw new TenantAccessException("النطاق خارج المحافظة");return type;
        }
        boolean allowed="district".equals(type)?Boolean.TRUE.equals(db.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM districts WHERE tenant_id=? AND id=? AND is_active)",Boolean.class,p.tenantId(),id)):
            Boolean.TRUE.equals(db.queryForObject("""
              SELECT EXISTS(SELECT 1 FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id
              WHERE s.tenant_id=? AND s.id=? AND s.status='active' AND d.is_active
              AND (? IN ('governorate_admin','central_ops') OR (?='school_principal' AND s.id=CAST(? AS uuid))
              OR (?='district_director' AND s.district_id=CAST(? AS uuid))))
              """,Boolean.class,p.tenantId(),id,p.roleCode(),p.roleCode(),p.schoolId(),p.roleCode(),p.districtId()));
        if(!allowed)throw new TenantAccessException("الجهة خارج نطاق الصلاحية أو غير نشطة");return type;
    }
    @GetMapping("/options")
    @Transactional(readOnly=true)
    public Map<String,Object> options(@AuthenticationPrincipal TaizUserPrincipal p){
        check(p);
        var schools=db.queryForList("""
            SELECT s.id,s.name_ar,d.name_ar AS district_name FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id
            WHERE s.tenant_id=? AND s.status='active' AND d.is_active
            AND (? IN ('governorate_admin','central_ops') OR (?='school_principal' AND s.id=CAST(? AS uuid))
            OR (?='district_director' AND s.district_id=CAST(? AS uuid))) ORDER BY d.name_ar,s.name_ar,s.id
            """,p.tenantId(),p.roleCode(),p.roleCode(),p.schoolId(),p.roleCode(),p.districtId());
        var districts="governorate_admin".equals(p.roleCode())?db.queryForList("SELECT id,name_ar FROM districts WHERE tenant_id=? AND is_active ORDER BY name_ar,id",p.tenantId()):List.<Map<String,Object>>of();
        return Map.of("roles",roles(p).stream().sorted().map(role->Map.of("code",role,"scope_type",scopeType(role))).toList(),
            "schools",schools,"districts",districts,"tenant_id",p.tenantId());
    }
    @GetMapping("/template")
    public ResponseEntity<byte[]> template(@AuthenticationPrincipal TaizUserPrincipal p){
        check(p);return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=taiz-account-roster.xlsx")
            .cacheControl(CacheControl.noStore()).body(RosterWorkbook.template());
    }
    @PostMapping("/import")
    @Transactional
    public Map<String,Object> upload(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,
        @RequestParam UUID scopeId,@RequestParam(defaultValue="true") boolean preview,@RequestParam MultipartFile file){
        String type=requireScope(p,role,scopeId);
        if(file.isEmpty()||file.getSize()>RosterWorkbook.MAX_BYTES)throw new IllegalArgumentException("الحد الأقصى 1 ميجابايت");
        List<RosterWorkbook.Entry> entries;
        try{entries=RosterWorkbook.read(file.getBytes());}catch(IOException e){throw new IllegalArgumentException("تعذر قراءة الملف");}
        if(preview)return Map.of("preview",true,"count",entries.size(),"sample",entries.stream().limit(10).map(e->Map.of("username",e.username(),"full_name_ar",e.fullNameAr())).toList());
        UUID batch=UUID.randomUUID();
        db.update("INSERT INTO account_roster_import_batches(id,tenant_id,scope_type,scope_id,role_code,imported_by,row_count,inserted_count,duplicate_count) VALUES(?,?,?,?,?,?,?,0,?)",batch,p.tenantId(),type,scopeId,role,p.userId(),entries.size(),entries.size());
        int inserted=0;
        for(var e:entries)inserted+=db.update("""
            INSERT INTO account_roster_entries(tenant_id,scope_type,scope_id,role_code,username,full_name_ar,normalized_name,imported_by,import_batch_id)
            VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT(tenant_id,scope_type,scope_id,role_code,username) DO NOTHING
            """,p.tenantId(),type,scopeId,role,e.username(),e.fullNameAr(),e.normalizedName(),p.userId(),batch);
        db.update("UPDATE account_roster_import_batches SET inserted_count=?,duplicate_count=? WHERE id=?",inserted,entries.size()-inserted,batch);
        if(inserted>0)audit.log(p.userId(),p.tenantId(),"school".equals(type)?scopeId:null,"ACCOUNT_ROSTER_IMPORTED",
            "school".equals(type)?"schools":"district".equals(type)?"districts":"tenants",scopeId,
            "{\"inserted\":"+inserted+"}",null);
        return Map.of("preview",false,"count",entries.size(),"inserted",inserted,"duplicates",entries.size()-inserted,"batch_id",batch);
    }
    @GetMapping("/import-history")
    @Transactional(readOnly=true)
    public Map<String,Object> importHistory(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,@RequestParam UUID scopeId,@RequestParam(defaultValue="0") int page){
        String type=requireScope(p,role,scopeId);
        if(page<0||page>10000)throw new IllegalArgumentException("صفحة غير صالحة");
        var rows=db.queryForList("""
            SELECT id,imported_at,row_count,inserted_count,duplicate_count FROM account_roster_import_batches
            WHERE tenant_id=? AND scope_type=? AND scope_id=? AND role_code=?
            ORDER BY imported_at DESC,id LIMIT 101 OFFSET ?
            """,p.tenantId(),type,scopeId,role,page*100);
        return Map.of("rows",rows.stream().limit(100).toList(),"has_more",rows.size()>100);
    }
    private static final String MATCH_SQL="""
        LEFT JOIN users u ON u.tenant_id=e.tenant_id AND u.username=e.username
          AND ((e.scope_type='school' AND u.school_id=e.scope_id)
            OR (e.scope_type='district' AND u.district_id=e.scope_id AND u.school_id IS NULL)
            OR (e.scope_type='governorate' AND u.school_id IS NULL AND u.district_id IS NULL AND u.tenant_id=e.scope_id))
          AND EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id
             WHERE ur.user_id=u.id AND r.code=e.role_code AND
        """+ActiveRoleService.VALID_SCOPE+") ";
    private static String status(Map<String,Object> row){
        if(row.get("reviewed_at")!=null)return "reviewed";
        if(row.get("user_id")==null)return "unlinked";
        if(!Objects.equals(row.get("normalized_name"),RosterWorkbook.normalize((String)row.get("account_name"))))return "name_conflict";
        return "pending_verification".equals(row.get("account_status"))?"matched_pending":"matched_other";
    }
    @GetMapping
    @Transactional(readOnly=true)
    public Map<String,Object> list(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,
        @RequestParam UUID scopeId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="") String search){
        String type=requireScope(p,role,scopeId);
        if(page<0||page>10000||search.length()>128)throw new IllegalArgumentException("تصفية غير صالحة");
        var rows=db.queryForList("""
            SELECT e.id,e.username,e.full_name_ar,e.normalized_name,e.reviewed_at,
              u.id AS user_id,u.full_name_ar AS account_name,u.account_status
            FROM account_roster_entries e
            """+MATCH_SQL+"""
            WHERE e.tenant_id=? AND e.scope_type=? AND e.scope_id=? AND e.role_code=?
            AND (strpos(e.full_name_ar,?)>0 OR strpos(e.username,?)>0 OR ?='')
            ORDER BY e.full_name_ar,e.id LIMIT 101 OFFSET ?
            """,p.tenantId(),type,scopeId,role,search,search,search,page*100);
        var result=new ArrayList<Map<String,Object>>();
        for(var row:rows.stream().limit(100).toList()){
            var copy=new LinkedHashMap<>(row);copy.put("match_status",status(row));copy.remove("normalized_name");copy.remove("user_id");result.add(copy);
        }
        return Map.of("rows",result,"has_more",rows.size()>100);
    }
    @GetMapping("/enrollment-matches")
    @Transactional(readOnly=true)
    public Map<String,Object> enrollmentMatches(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam UUID scopeId,
        @RequestParam(defaultValue="0") int page){
        requireScope(p,"student",scopeId);
        if(page<0||page>10000)throw new IllegalArgumentException("صفحة غير صالحة");
        var requests=db.queryForList("""
            SELECT id,full_name_ar,requested_grade_code FROM enrollment_requests
            WHERE tenant_id=? AND school_id=? AND request_status='pending' AND requested_role='student'
            ORDER BY created_at DESC,id LIMIT 101 OFFSET ?
            """,p.tenantId(),scopeId,page*100);
        var results=new ArrayList<Map<String,Object>>();
        for(var request:requests.stream().limit(100).toList()){
            var count=db.queryForObject("""
                SELECT COUNT(*) FROM account_roster_entries
                WHERE tenant_id=? AND scope_type='school' AND scope_id=? AND role_code='student' AND normalized_name=?
                """,Long.class,p.tenantId(),scopeId,RosterWorkbook.normalize((String)request.get("full_name_ar")));
            var row=new LinkedHashMap<>(request);row.put("name_matches",count);results.add(row);
        }
        return Map.of("rows",results,"has_more",requests.size()>100);
    }
    public record Review(@NotNull UUID entryId,@NotBlank @Size(max=1000) String note,boolean identityVerified){}
    @PostMapping("/review")
    @Transactional
    public Map<String,Object> review(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,
        @RequestParam UUID scopeId,@Valid @RequestBody Review request){
        String type=requireScope(p,role,scopeId);
        if(!request.identityVerified()||request.note().strip().isEmpty())throw new IllegalArgumentException("يجب التحقق من الهوية وتوثيق المرجع الإداري");
        var locked=db.queryForList("SELECT id FROM account_roster_entries WHERE id=? AND tenant_id=? AND scope_type=? AND scope_id=? AND role_code=? AND reviewed_at IS NULL FOR UPDATE",
            request.entryId(),p.tenantId(),type,scopeId,role);
        if(locked.isEmpty())throw new IllegalArgumentException("السجل غير متاح للمراجعة أو سبق اعتماده");
        var rows=db.queryForList("""
            SELECT e.id,e.normalized_name,e.reviewed_at,u.id AS user_id,u.full_name_ar AS account_name,u.account_status
            FROM account_roster_entries e
            """+MATCH_SQL+" WHERE e.id=?",request.entryId());
        if(rows.size()!=1||!"matched_pending".equals(status(rows.get(0))))throw new IllegalArgumentException("لم يعد الحساب مطابقاً وقيد التحقق");
        UUID userId=(UUID)rows.get(0).get("user_id");
        if(userId.equals(p.userId()))throw new TenantAccessException("لا يمكن اعتماد مطابقة حسابك");
        // Record an administrative verification only. No account activation, role creation or MFA changes.
        db.update("UPDATE account_roster_entries SET reviewed_user_id=?,reviewed_by=?,reviewed_at=NOW(),review_note=? WHERE id=?",
            userId,p.userId(),request.note().strip(),request.entryId());
        audit.log(p.userId(),p.tenantId(),"school".equals(type)?scopeId:null,"ACCOUNT_ROSTER_MATCH_REVIEWED","account_roster_entries",request.entryId(),"{}",null);
        return Map.of("message_ar","تم توثيق مطابقة الحساب إدارياً؛ لم يتم تفعيل الحساب أو تغيير صلاحياته");
    }
}
