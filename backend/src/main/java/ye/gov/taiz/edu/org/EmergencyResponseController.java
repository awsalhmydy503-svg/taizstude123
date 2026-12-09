package ye.gov.taiz.edu.org;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.util.*;

@RestController
@RequestMapping("/emergency-cases")
@PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR')")
public class EmergencyResponseController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    public EmergencyResponseController(JdbcTemplate db,AuditLogService audit){this.db=db;this.audit=audit;}

    record Scope(UUID tenant, UUID district, boolean approve){}
    static Scope scope(TaizUserPrincipal p){
        if(p==null||p.tenantId()==null||p.userId()==null||p.roleCode()==null)
            throw new TenantAccessException("نطاق الحساب غير صالح");
        return switch(p.roleCode()){
            case "governorate_admin","central_ops" -> new Scope(p.tenantId(),null,true);
            case "district_director" -> {
                if(p.districtId()==null)throw new TenantAccessException("الحساب غير مرتبط بمديرية");
                yield new Scope(p.tenantId(),p.districtId(),false);
            }
            default -> throw new TenantAccessException("غير مخول بإدارة الاستجابة");
        };
    }
    private static final String SCOPE="s.tenant_id=? AND d.tenant_id=s.tenant_id AND (CAST(? AS uuid) IS NULL OR s.district_id=CAST(? AS uuid))";
    private static final String FROM=" FROM emergency_response_cases e JOIN schools s ON s.id=e.school_id AND s.tenant_id=e.tenant_id JOIN districts d ON d.id=s.district_id ";
    private static final String SELECT="SELECT e.id,e.school_id,s.name_ar AS school_name,d.name_ar AS district_name,e.title,e.cause,e.severity,e.learning_mode,e.response_plan,e.state,e.version,e.created_at,e.updated_at,e.activated_at,e.closed_at,e.closure_note"+FROM;
    private static final Set<String> CAUSES=Set.of("security","connectivity","closure","disaster","other");
    private static final Set<String> SEVERITIES=Set.of("medium","high","critical");
    private static final Set<String> MODES=Set.of("synchronous","asynchronous","alternative","community","paused");
    public record Create(@NotNull UUID id,@NotNull UUID schoolId,
        @NotBlank @Size(min=3,max=180) String title,@NotBlank String cause,
        @NotBlank String severity,@NotBlank String learningMode,
        @NotBlank @Size(min=10,max=4000) String responsePlan){}
    public record Transition(@NotNull @Min(1) Integer version,@NotBlank String action,@Size(max=2000) String note){}
    private static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"تغيرت حالة السجل، حدّث القائمة قبل إعادة المحاولة");}
    private static String checked(String s,int min,int max){
        if(s==null||s.strip().length()<min||s.strip().length()>max)throw new IllegalArgumentException("النص المطلوب غير صالح");
        return s.strip();
    }
    @GetMapping
    @Transactional(readOnly=true)
    public Map<String,Object> list(@AuthenticationPrincipal TaizUserPrincipal p){
        Scope a=scope(p);
        var rows=db.queryForList(SELECT+" WHERE "+SCOPE+" ORDER BY CASE e.state WHEN 'active' THEN 0 WHEN 'draft' THEN 1 ELSE 2 END,e.updated_at DESC,e.id LIMIT 200",a.tenant(),a.district(),a.district());
        var counts=db.queryForMap("SELECT count(*) AS total,count(*) FILTER(WHERE e.state='draft') AS drafts,count(*) FILTER(WHERE e.state='active') AS active,count(*) FILTER(WHERE e.state='resolved') AS resolved,count(*) FILTER(WHERE e.state='cancelled') AS cancelled"+FROM+" WHERE "+SCOPE,a.tenant(),a.district(),a.district());
        var schools=db.queryForList("SELECT s.id,s.name_ar,d.name_ar AS district_name FROM schools s JOIN districts d ON d.id=s.district_id WHERE "+SCOPE+" AND s.status='active' AND d.is_active ORDER BY d.name_ar,s.name_ar,s.id",a.tenant(),a.district(),a.district());
        return Map.of("cases",rows,"counts",counts,"schools",schools,"canApprove",a.approve(),"scope",a.district()==null?"governorate":"district","limit",200);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String,Object> create(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Create r){
        Scope a=scope(p);
        if(r==null||r.id()==null||r.schoolId()==null||r.cause()==null||r.severity()==null||r.learningMode()==null||
            !CAUSES.contains(r.cause())||!SEVERITIES.contains(r.severity())||!MODES.contains(r.learningMode()))
            throw new IllegalArgumentException("بيانات الحالة غير صالحة");
        String title=checked(r.title(),3,180),plan=checked(r.responsePlan(),10,4000);
        var school=db.queryForList("SELECT s.id FROM schools s JOIN districts d ON d.id=s.district_id WHERE "+SCOPE+" AND s.id=? AND s.status='active' AND d.is_active FOR UPDATE OF s",a.tenant(),a.district(),a.district(),r.schoolId());
        if(school.isEmpty())throw new TenantAccessException("المدرسة خارج نطاق الحساب أو غير نشطة");
        if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM emergency_response_cases WHERE school_id=? AND state IN ('draft','active'))",Boolean.class,r.schoolId())))throw conflict();
        int changed=db.update("""
            INSERT INTO emergency_response_cases(id,tenant_id,school_id,title,cause,severity,learning_mode,response_plan,created_by,updated_by)
            VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
            """,r.id(),a.tenant(),r.schoolId(),title,r.cause(),r.severity(),r.learningMode(),plan,p.userId(),p.userId());
        if(changed!=1)throw conflict();
        audit.log(p.userId(),a.tenant(),r.schoolId(),"EMERGENCY_CASE_CREATED","emergency_response_cases",r.id(),"{\"state\":\"draft\"}",null);
        return Map.of("id",r.id(),"state","draft","version",1);
    }

    @PostMapping("/{id}/transition")
    @Transactional
    public Map<String,Object> transition(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Transition r){
        Scope a=scope(p);
        if(r==null||r.version()==null||r.version()<1||r.action()==null)throw new IllegalArgumentException("إجراء غير صالح");
        var rows=db.queryForList("SELECT e.school_id,e.state,e.version,s.status AS school_status,d.is_active"+FROM+" WHERE "+SCOPE+" AND e.id=? FOR UPDATE OF e",a.tenant(),a.district(),a.district(),id);
        if(rows.isEmpty())throw new TenantAccessException("الحالة خارج نطاق الحساب");
        var row=rows.getFirst();String current=(String)row.get("state");
        if(!r.version().equals(row.get("version")))throw conflict();
        String next,note=null;
        switch(r.action()){
            case "activate" -> {
                if(!a.approve())throw new TenantAccessException("اعتماد الاستجابة من اختصاص الإدارة المركزية");
                if(!current.equals("draft")||!"active".equals(row.get("school_status"))||!Boolean.TRUE.equals(row.get("is_active")))throw conflict();next="active";
            }
            case "resolve" -> {
                if(!a.approve())throw new TenantAccessException("إغلاق الاستجابة من اختصاص الإدارة المركزية");
                if(!current.equals("active"))throw conflict();next="resolved";note=checked(r.note(),3,2000);
            }
            case "cancel" -> {
                if(!a.approve())throw new TenantAccessException("إلغاء المسودة من اختصاص الإدارة المركزية");
                if(!current.equals("draft"))throw conflict();next="cancelled";note=checked(r.note(),3,2000);
            }
            default -> throw new IllegalArgumentException("إجراء غير صالح");
        }
        int changed=db.update("""
            UPDATE emergency_response_cases SET state=?,version=version+1,updated_by=?,updated_at=CURRENT_TIMESTAMP,
              activated_at=CASE WHEN ?='active' THEN CURRENT_TIMESTAMP ELSE activated_at END,
              closed_at=CASE WHEN ? IN ('resolved','cancelled') THEN CURRENT_TIMESTAMP ELSE closed_at END,
              closure_note=?
            WHERE id=? AND tenant_id=? AND version=? AND state=?
            """,next,p.userId(),next,next,note,id,a.tenant(),r.version(),current);
        if(changed!=1)throw conflict();
        audit.log(p.userId(),a.tenant(),(UUID)row.get("school_id"),"EMERGENCY_CASE_TRANSITION","emergency_response_cases",id,"{\"state\":\""+next+"\"}",null);
        return Map.of("id",id,"state",next,"version",r.version()+1);
    }
}
