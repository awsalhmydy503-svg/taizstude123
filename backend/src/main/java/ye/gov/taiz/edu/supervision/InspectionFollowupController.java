package ye.gov.taiz.edu.supervision;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.util.*;

@RestController
@RequestMapping("/inspection-followups")
public class InspectionFollowupController {
 private final JdbcTemplate db;
 private final ActiveRoleService roles;
 private final AuditLogService audit;
 public InspectionFollowupController(JdbcTemplate db,ActiveRoleService roles,AuditLogService audit){this.db=db;this.roles=roles;this.audit=audit;}
 private static final String SCOPE="""
 FROM inspection_visits v JOIN schools s ON s.id=v.school_id AND s.status='active'
 JOIN districts d ON d.id=s.district_id AND d.tenant_id=s.tenant_id AND d.is_active
 LEFT JOIN inspection_followups f ON f.visit_id=v.id
 WHERE s.tenant_id=? AND v.status IN ('completed','follow_up')
 AND NULLIF(BTRIM(v.recommendations),'') IS NOT NULL
 AND (? IN ('governorate_admin','central_ops') OR (?='district_director' AND s.district_id=CAST(? AS uuid))
 OR (?='school_principal' AND s.id=CAST(? AS uuid))
 OR (?='supervisor' AND s.district_id=CAST(? AS uuid) AND EXISTS(
 SELECT 1 FROM supervisor_assignments sa JOIN supervisors sup ON sup.id=sa.supervisor_id
 WHERE sa.school_id=s.id AND sup.user_id=?)))
 """;
 private Object[] scope(TaizUserPrincipal p){
  if(p==null||p.roleCode()==null||!Set.of("governorate_admin","central_ops","district_director","school_principal","supervisor").contains(p.roleCode())||!roles.isActive(p))throw new TenantAccessException("خارج نطاق الصلاحية");
  return new Object[]{p.tenantId(),p.roleCode(),p.roleCode(),p.districtId(),p.roleCode(),p.schoolId(),p.roleCode(),p.districtId(),p.userId()};
 }
 private Map<String,Object> lock(UUID id,TaizUserPrincipal p){
  var args=new ArrayList<>(Arrays.asList(scope(p)));args.add(id);
  var rows=db.queryForList("SELECT v.school_id "+SCOPE+" AND v.id=? FOR UPDATE OF v",args.toArray());
  if(rows.isEmpty())throw new TenantAccessException("الزيارة خارج نطاق الصلاحية");
  var row=rows.getFirst();
  var current=db.queryForList("SELECT state,revision,submitted_by FROM inspection_followups WHERE visit_id=?",id);
  if(current.isEmpty()){row.put("revision",0);row.put("state",null);}else row.putAll(current.getFirst());
  return row;
 }
 @GetMapping
 @PreAuthorize("hasAnyRole('GOVERNORATE_ADMIN','CENTRAL_OPS','DISTRICT_DIRECTOR','SUPERVISOR','SCHOOL_PRINCIPAL')")
 @Transactional(readOnly=true)
 public List<Map<String,Object>> list(@AuthenticationPrincipal TaizUserPrincipal p){
  return db.queryForList("""
  SELECT v.id,s.name_ar AS school_name,d.name_ar AS district_name,v.scheduled_date,v.follow_up_date,
  v.recommendations,COALESCE(f.state,'pending') AS state,COALESCE(f.revision,0) AS revision,
  f.action_taken,f.evidence_notes,f.review_notes,
  COALESCE(v.follow_up_date < (NOW() AT TIME ZONE 'Asia/Aden')::date AND COALESCE(f.state,'pending')<>'verified',FALSE) AS overdue
  """+SCOPE+" ORDER BY v.scheduled_date DESC,v.id LIMIT 200",scope(p));
 }
 public record Submission(String actionTaken,String evidenceNotes,int expectedRevision){}
 public record Review(String decision,String notes,int expectedRevision){}
 private String required(String value){if(value==null||value.isBlank()||value.length()>4000)throw new IllegalArgumentException("أدخل نصاً صالحاً حتى 4000 حرف");return value.trim();}
 private void history(UUID id,TaizUserPrincipal p,String event,UUID school){
  db.update("INSERT INTO inspection_followup_history(visit_id,revision,state,actor_id,action_taken,evidence_notes,review_notes) SELECT visit_id,revision,state,?,action_taken,evidence_notes,review_notes FROM inspection_followups WHERE visit_id=?",p.userId(),id);
  audit.log(p.userId(),p.tenantId(),school,event,"inspection_followups",id,"{}",null);
 }
 @PostMapping("/{id}/submit")
 @PreAuthorize("hasRole('SCHOOL_PRINCIPAL')")
 @Transactional
 public Map<String,Object> submit(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@RequestBody Submission req){
  if(p==null||!"school_principal".equals(p.roleCode()))throw new TenantAccessException("إدارة المدرسة فقط");
  var v=lock(id,p);
  if(((Number)v.get("revision")).intValue()!=req.expectedRevision()||(v.get("state")!=null&&!"returned".equals(v.get("state"))))throw new IllegalArgumentException("تغيرت حالة المتابعة؛ حدّث القائمة");
  db.update("""
  INSERT INTO inspection_followups(visit_id,state,action_taken,evidence_notes,submitted_by) VALUES (?,'submitted',?,?,?)
  ON CONFLICT(visit_id) DO UPDATE SET state='submitted',action_taken=EXCLUDED.action_taken,evidence_notes=EXCLUDED.evidence_notes,submitted_by=EXCLUDED.submitted_by,submitted_at=NOW(),reviewed_by=NULL,reviewed_at=NULL,review_notes=NULL,revision=inspection_followups.revision+1
  """,id,required(req.actionTaken()),required(req.evidenceNotes()),p.userId());
  db.update("UPDATE inspection_visits SET status='follow_up',completion_percentage=0 WHERE id=?",id);
  history(id,p,"INSPECTION_FOLLOWUP_SUBMITTED",(UUID)v.get("school_id"));
  return Map.of("message_ar","تم إرسال الإجراء للمراجعة");
 }
 @PostMapping("/{id}/review")
 @PreAuthorize("hasRole('SUPERVISOR')")
 @Transactional
 public Map<String,Object> review(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@RequestBody Review req){
  if(p==null||!"supervisor".equals(p.roleCode()))throw new TenantAccessException("الموجه المكلف فقط");
  var v=lock(id,p);
  if(!"submitted".equals(v.get("state"))||((Number)v.get("revision")).intValue()!=req.expectedRevision()||p.userId().equals(v.get("submitted_by")))throw new IllegalArgumentException("لا يمكن مراجعة الإجراء في حالته الحالية");
  if(req.decision()==null||!Set.of("returned","verified").contains(req.decision()))throw new IllegalArgumentException("قرار غير صالح");
  db.update("UPDATE inspection_followups SET state=?,review_notes=?,reviewed_by=?,reviewed_at=NOW(),revision=revision+1 WHERE visit_id=?",req.decision(),required(req.notes()),p.userId(),id);
  db.update("UPDATE inspection_visits SET completion_percentage=?,status=? WHERE id=?","verified".equals(req.decision())?100:0,"verified".equals(req.decision())?"completed":"follow_up",id);
  history(id,p,"INSPECTION_FOLLOWUP_"+req.decision().toUpperCase(Locale.ROOT),(UUID)v.get("school_id"));
  return Map.of("message_ar","verified".equals(req.decision())?"تم اعتماد إغلاق المتابعة":"أعيد الإجراء للاستكمال");
 }
}
