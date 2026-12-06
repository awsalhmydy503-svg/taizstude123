package ye.gov.taiz.edu.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@RestController
@RequestMapping("/account-registration")
public class AccountRegistrationController {
    private final JdbcTemplate db;
    private final AccountRosterController rosters;
    private final AuditLogService audit;
    private final LoginRateLimiter limiter;
    private final SecureRandom random=new SecureRandom();
    private static final String ADMIN="hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR','SCHOOL_PRINCIPAL')";
    private static final Set<String> SCHOOL=Set.of("student","lecturer","guardian","school_principal");
    private static final Set<String> DISTRICT=Set.of("district_director","supervisor");
    private static final Set<String> OFFICE=Set.of("governorate_admin","central_ops","exam_committee","noc_soc_engineer");
    public AccountRegistrationController(JdbcTemplate db,AccountRosterController rosters,AuditLogService audit,LoginRateLimiter limiter){
        this.db=db;this.rosters=rosters;this.audit=audit;this.limiter=limiter;
    }
    public record Application(@NotBlank @Size(max=40) String role,@NotNull UUID institutionId,
        @NotBlank @Size(max=128) String username,@NotBlank @Size(max=250) String fullNameAr){}
    public record Tracking(@NotBlank @Pattern(regexp="[a-fA-F0-9]{64}") String code){}
    public record Decision(@NotNull UUID requestId,@NotBlank @Size(max=30) String decision,
        @NotBlank @Size(max=1000) String reference,boolean identityVerified){}
    public record ReviewBatch(@NotEmpty @Size(max=20) List<@NotNull @Valid Decision> decisions){}
    record Scope(UUID tenant,String type,UUID id){}
    static String digest(String token){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private ResponseEntity<Map<String,Object>> limited(HttpServletRequest req,String operation){
        var result=limiter.admitRegistration(req.getRemoteAddr(),operation);
        if(result==LoginRateLimiter.Decision.ALLOWED)return null;
        return ResponseEntity.status(result==LoginRateLimiter.Decision.LIMITED?429:503)
            .header("Retry-After","60").cacheControl(CacheControl.noStore())
            .body(Map.of("message_ar","خدمة الطلبات غير متاحة مؤقتاً؛ حاول لاحقاً"));
    }
    private Scope scope(Application a){
        String type;
        List<Map<String,Object>> rows;
        if(SCHOOL.contains(a.role())){
            type="school";
            rows=db.queryForList("""
                SELECT s.tenant_id FROM schools s JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id
                JOIN tenants t ON t.id=s.tenant_id AND t.is_active
                WHERE s.id=? AND s.status='active' AND d.is_active
                """,a.institutionId());
        }else if(DISTRICT.contains(a.role())||OFFICE.contains(a.role())){
            type=DISTRICT.contains(a.role())?"district":"governorate";
            rows=db.queryForList("""
                SELECT d.tenant_id FROM districts d JOIN tenants t ON t.id=d.tenant_id AND t.is_active
                WHERE d.id=? AND d.is_active
                """,a.institutionId());
        }else throw new IllegalArgumentException("الصفة غير صالحة");
        if(rows.size()!=1)throw new IllegalArgumentException("الجهة المختارة غير متاحة");
        UUID tenant=(UUID)rows.getFirst().get("tenant_id");
        return new Scope(tenant,type,"governorate".equals(type)?tenant:a.institutionId());
    }
    @PostMapping("/submit")
    @Transactional
    public ResponseEntity<Map<String,Object>> submit(@Valid @RequestBody Application a,HttpServletRequest req){
        var blocked=limited(req,"submit");if(blocked!=null)return blocked;
        String username=a.username().strip(),name=a.fullNameAr().strip(),normalized=RosterWorkbook.normalize(name);
        if(username.isBlank()||username.length()>100||username.chars().anyMatch(c->Character.isWhitespace(c)||Character.isISOControl(c))
            ||name.chars().anyMatch(Character::isISOControl)||normalized.isBlank()||normalized.length()>250)
            throw new IllegalArgumentException("تحقق من الاسم واسم المستخدم");
        Scope target=scope(a);
        byte[] secret=new byte[32];random.nextBytes(secret);String token=HexFormat.of().formatHex(secret);
        db.update("""
            INSERT INTO account_registration_requests(tenant_id,scope_type,scope_id,role_code,username,full_name_ar,normalized_name,tracking_hash)
            VALUES(?,?,?,?,?,?,?,?)
            """,target.tenant(),target.type(),target.id(),a.role(),username,name,normalized,digest(token));
        // No roster lookup or user enumeration in the public response. No account is created.
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(Map.of(
            "tracking_code",token,"status","pending","message_ar","تم استلام طلب الحساب؛ احتفظ برمز المتابعة سراً"));
    }
    @PostMapping("/track")
    @Transactional(readOnly=true)
    public ResponseEntity<Map<String,Object>> track(@Valid @RequestBody Tracking request,HttpServletRequest req){
        var blocked=limited(req,"track");if(blocked!=null)return blocked;
        var rows=db.queryForList("SELECT request_status,reviewed_at FROM account_registration_requests WHERE tracking_hash=?",
            digest(request.code().toLowerCase(Locale.ROOT)));
        if(rows.isEmpty())return ResponseEntity.status(404).cacheControl(CacheControl.noStore()).body(Map.of("message_ar","رمز المتابعة غير صالح"));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rows.getFirst());
    }
    @GetMapping("/requests")
    @PreAuthorize(ADMIN)
    @Transactional(readOnly=true)
    public Map<String,Object> requests(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,@RequestParam UUID scopeId,
        @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="pending") String status){
        String type=rosters.requireScope(p,role,scopeId);
        if(page<0||page>10000||!Set.of("pending","approved","returned_for_correction","rejected").contains(status))throw new IllegalArgumentException("تصفية غير صالحة");
        var rows=db.queryForList("""
            SELECT a.id,a.username,a.full_name_ar,a.created_at,a.request_status,a.reviewed_at, EXISTS(SELECT 1 FROM account_activation_invites i WHERE i.request_id=a.id) AS invitation_issued, EXISTS(SELECT 1 FROM account_activation_invites i JOIN users u ON u.id=i.user_id WHERE i.request_id=a.id AND i.consumed_at IS NULL AND i.expires_at<=NOW() AND u.account_status='pending_verification') AS invitation_expired,
              CASE WHEN e.id IS NULL THEN 'unlinked'
                WHEN e.normalized_name<>a.normalized_name THEN 'name_conflict'
                WHEN EXISTS(SELECT 1 FROM account_registration_requests x WHERE x.reviewed_roster_id=e.id AND x.id<>a.id)
                THEN 'already_claimed' ELSE 'matched' END AS match_status
            FROM account_registration_requests a LEFT JOIN account_roster_entries e
              ON e.tenant_id=a.tenant_id AND e.scope_type=a.scope_type AND e.scope_id=a.scope_id AND e.role_code=a.role_code AND e.username=a.username
            WHERE a.tenant_id=? AND a.scope_type=? AND a.scope_id=? AND a.role_code=? AND a.request_status=?
            ORDER BY a.created_at DESC,a.id LIMIT 101 OFFSET ?
            """,p.tenantId(),type,scopeId,role,status,page*100);
        return Map.of("rows",rows.stream().limit(100).toList(),"has_more",rows.size()>100,"can_issue","school_principal".equals(p.roleCode())&&Set.of("student","guardian").contains(role));
    }
    @PostMapping("/review")
    @PreAuthorize(ADMIN)
    @Transactional
    public Map<String,Object> review(@AuthenticationPrincipal TaizUserPrincipal p,@RequestParam String role,@RequestParam UUID scopeId,
        @Valid @RequestBody ReviewBatch request){
        String type=rosters.requireScope(p,role,scopeId);
        if(request.decisions().size()>20||request.decisions().stream().map(Decision::requestId).distinct().count()!=request.decisions().size())
            throw new IllegalArgumentException("اختر حتى 20 طلباً مختلفاً");
        var decisions=request.decisions().stream().sorted(Comparator.comparing(Decision::requestId)).toList();
        for(var decision:decisions){
            if(!Set.of("approved","returned_for_correction","rejected").contains(decision.decision())||decision.reference().strip().isEmpty())
                throw new IllegalArgumentException("القرار أو المرجع غير صالح");
            var rows=db.queryForList("""
                SELECT username,normalized_name FROM account_registration_requests
                WHERE id=? AND tenant_id=? AND scope_type=? AND scope_id=? AND role_code=? AND request_status='pending' FOR UPDATE
                """,decision.requestId(),p.tenantId(),type,scopeId,role);
            if(rows.size()!=1)throw new IllegalArgumentException("يوجد طلب خارج النطاق أو سبق مراجعته؛ لم تحفظ المجموعة");
            var row=rows.getFirst();String username=(String)row.get("username");
            if(username.equals(p.username()))throw new IllegalArgumentException("لا يمكنك مراجعة طلب باسم حسابك");
            UUID rosterId=null;
            if("approved".equals(decision.decision())){
                if(!decision.identityVerified())throw new IllegalArgumentException("يلزم التحقق المستقل لكل طلب قبل الموافقة");
                var matches=db.queryForList("""
                    SELECT id FROM account_roster_entries
                    WHERE tenant_id=? AND scope_type=? AND scope_id=? AND role_code=? AND username=? AND normalized_name=? FOR UPDATE
                    """,p.tenantId(),type,scopeId,role,username,row.get("normalized_name"));
                if(matches.size()!=1)throw new IllegalArgumentException("لم يعد الكشف مطابقاً لأحد الطلبات؛ لم تحفظ المجموعة");
                rosterId=(UUID)matches.getFirst().get("id");
                if(Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM account_registration_requests WHERE reviewed_roster_id=?)",Boolean.class,rosterId)))
                    throw new IllegalArgumentException("سبق اعتماد طلب لهذا السجل؛ لم تحفظ المجموعة");
            }
            db.update("""
                UPDATE account_registration_requests SET request_status=?,reviewed_at=NOW(),reviewed_by=?,reviewed_roster_id=?,review_note=?
                WHERE id=?
                """,decision.decision(),p.userId(),rosterId,decision.reference().strip(),decision.requestId());
            audit.log(p.userId(),p.tenantId(),"school".equals(type)?scopeId:null,"ACCOUNT_REQUEST_"+decision.decision().toUpperCase(Locale.ROOT),
                "account_registration_requests",decision.requestId(),"{}",null);
        }
        return Map.of("count",decisions.size(),"message_ar","تم حفظ القرارات الإدارية؛ لم تُنشأ حسابات أو تُغيّر صلاحيات");
    }
}
