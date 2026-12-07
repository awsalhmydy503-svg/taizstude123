package ye.gov.taiz.edu.ops;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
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
public class OperationsNocController {
    @Value("${taiz.database.tidb:false}")
    private boolean tidb;

    private Object uuidParameter(UUID id) {
        return tidb && id != null ? id.toString() : id;
    }

 private final JdbcTemplate db;
 private final ActiveRoleService roles;
 private final AuditLogService audit;
 private static final Set<String> OPS=Set.of("noc_soc_engineer","governorate_admin","central_ops");
 private static final Set<String> CATEGORIES=Set.of("streaming_quality","school_network","exam_session","account_access","other");
 public OperationsNocController(JdbcTemplate db,ActiveRoleService roles,AuditLogService audit){this.db=db;this.roles=roles;this.audit=audit;}
 private void active(TaizUserPrincipal p){if(p==null||!roles.isActive(p))throw new TenantAccessException("الحساب أو نطاقه غير نشط");}
 private void ops(TaizUserPrincipal p){active(p);if(!OPS.contains(p.roleCode()))throw new TenantAccessException("مركز العمليات فقط");}
 private static final String SCOPED="""
 FROM support_tickets st JOIN users opener ON opener.id=st.opened_by
 LEFT JOIN schools s ON s.id=st.school_id
 WHERE st.recorded_v2 AND opener.tenant_id=? AND (st.school_id IS NULL OR s.tenant_id=opener.tenant_id)
 """;
 @GetMapping("/ops/dashboard")
 @PreAuthorize("hasAnyRole('NOC_SOC_ENGINEER','GOVERNORATE_ADMIN','CENTRAL_OPS')")
 @Transactional(readOnly=true)
 public Map<String,Object> getNocDashboard(@AuthenticationPrincipal TaizUserPrincipal p){
  ops(p);
  var counts=db.queryForMap("""
    SELECT COUNT(*) AS tickets_total,COUNT(CASE WHEN st.status IN ('open','assigned','escalated') THEN 1 END) AS tickets_open,
    COUNT(CASE WHEN st.priority='P1' AND st.status IN ('open','assigned','escalated') THEN 1 END) AS urgent_open,
    COUNT(CASE WHEN st.status IN ('resolved','closed') THEN 1 END) AS tickets_resolved
    """+SCOPED,uuidParameter(p.tenantId()));
  Long live=db.queryForObject("""
    SELECT COUNT(*) FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
    JOIN schools s ON s.id=vc.school_id WHERE s.tenant_id=? AND s.status='active' AND ls.session_status='live'
    """,Long.class,uuidParameter(p.tenantId()));
  var result=new LinkedHashMap<String,Object>(counts);
  result.put("active_live_rooms",live);
  result.put("database_status","reachable");
  result.put("telemetry_status","not_configured");
  result.put("generated_at",java.time.Instant.now().toString());
  return result;
 }
 @GetMapping("/support-tickets")
 @Transactional(readOnly=true)
 public List<Map<String,Object>> listTickets(@AuthenticationPrincipal TaizUserPrincipal p){
  active(p);
  return db.queryForList("""
    SELECT st.id,COALESCE(s.name_ar,'الإدارة المركزية') AS school_name_ar,st.category,st.priority,st.subject_ar,st.status,st.created_at,st.revision,
      (SELECT h.notes FROM support_ticket_history h WHERE h.ticket_id=st.id ORDER BY h.created_at DESC,h.id DESC LIMIT 1) AS last_notes
    """+SCOPED+" AND (? OR st.opened_by=? OR (?='school_principal' AND st.school_id=?)) ORDER BY st.created_at DESC,st.id LIMIT 200",
    uuidParameter(p.tenantId()),OPS.contains(p.roleCode()),uuidParameter(p.userId()),p.roleCode(),uuidParameter(p.schoolId()));
 }
 public record CreateSupportTicketPayload(String category,String priority,String subjectAr){}
 @PostMapping("/support-tickets")
 @Transactional
 public ResponseEntity<Map<String,Object>> openSupportTicket(@RequestBody CreateSupportTicketPayload payload,@AuthenticationPrincipal TaizUserPrincipal p){
  active(p);
  if(payload==null||payload.category()==null||!CATEGORIES.contains(payload.category())||payload.priority()==null||!Set.of("P1","P2","P3","P4").contains(payload.priority())||payload.subjectAr()==null||payload.subjectAr().isBlank()||payload.subjectAr().length()>250)throw new IllegalArgumentException("تحقق من بيانات البلاغ");
  UUID id=UUID.randomUUID();
  db.update("INSERT INTO support_tickets(id,school_id,opened_by,category,priority,subject_ar,status,recorded_v2) VALUES (?,?,?,?,?,?,'open',TRUE)",uuidParameter(id),uuidParameter(p.schoolId()),uuidParameter(p.userId()),payload.category(),payload.priority(),payload.subjectAr().trim());
  audit.log(p.userId(),p.tenantId(),p.schoolId(),"SUPPORT_TICKET_OPENED","support_tickets",id,"{}",null);
  return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("ticket_id",id,"status","open","message_ar","تم تسجيل البلاغ؛ بانتظار معالجة فريق الدعم"));
 }
 public record Transition(String status,String notes,int expectedRevision){}
 @PostMapping("/support-tickets/{id}/transition")
 @PreAuthorize("hasAnyRole('NOC_SOC_ENGINEER','GOVERNORATE_ADMIN','CENTRAL_OPS')")
 @Transactional
 public Map<String,Object> transition(@PathVariable UUID id,@RequestBody Transition req,@AuthenticationPrincipal TaizUserPrincipal p){
  ops(p);
  var rows=db.queryForList("SELECT st.status,st.revision,st.school_id "+SCOPED+" AND st.id=? "+(tidb ? "FOR UPDATE" : "FOR UPDATE OF st"),uuidParameter(p.tenantId()),uuidParameter(id));
  if(rows.isEmpty())throw new TenantAccessException("البلاغ خارج النطاق");
  var row=rows.getFirst();String previous=(String)row.get("status");
  var allowed=switch(previous){case "open"->Set.of("assigned","escalated");case "assigned"->Set.of("escalated","resolved");case "escalated"->Set.of("assigned","resolved");case "resolved"->Set.of("assigned","closed");default->Set.<String>of();};
  if(req==null||req.status()==null||!allowed.contains(req.status())||req.expectedRevision()!=((Number)row.get("revision")).intValue()||req.notes()==null||req.notes().isBlank()||req.notes().length()>2000)throw new IllegalArgumentException("الإجراء غير صالح أو تغيرت حالة البلاغ");
  db.update("UPDATE support_tickets SET status=?,revision=revision+1 WHERE id=?",req.status(),uuidParameter(id));
  db.update("INSERT INTO support_ticket_history(ticket_id,actor_id,from_status,to_status,notes) VALUES (?,?,?,?,?)",uuidParameter(id),uuidParameter(p.userId()),previous,req.status(),req.notes().trim());
  audit.log(p.userId(),p.tenantId(),row.get("school_id") == null ? null : UUID.fromString(row.get("school_id").toString()),"SUPPORT_TICKET_TRANSITION","support_tickets",id,"{}",null);
  return Map.of("message_ar","تم تحديث حالة البلاغ");
 }
}
