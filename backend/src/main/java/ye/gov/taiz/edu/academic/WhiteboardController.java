package ye.gov.taiz.edu.academic;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.util.*;

@RestController
@RequestMapping("/live-sessions/{sessionId}/whiteboard")
public class WhiteboardController {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public WhiteboardController(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}

    public record Point(int x,int y){}
    public record Stroke(String color,int width,List<Point> points){}
    public record Board(int revision,List<Stroke> strokes){}
    public record Update(@Min(0) int revision,@NotNull List<Stroke> strokes){}

    private void authorize(UUID id,TaizUserPrincipal p,boolean write){
        if(p==null||p.schoolId()==null||p.tenantId()==null||
          !(write?"lecturer".equals(p.roleCode()):List.of("lecturer","student","school_principal").contains(p.roleCode())))
            throw new TenantAccessException("غير مصرح باستخدام السبورة");
        var rows=db.queryForList("""
            SELECT ls.id FROM live_sessions ls JOIN virtual_classrooms vc ON vc.id=ls.classroom_id
            JOIN schools s ON s.id=vc.school_id AND s.status='active'
            JOIN teachers t ON t.id=vc.lecturer_id AND t.school_id=s.id
            JOIN users tu ON tu.id=t.user_id AND tu.tenant_id=s.tenant_id AND tu.school_id=s.id AND tu.account_status='active'
            JOIN class_sections cs ON cs.id=vc.class_section_id AND cs.school_id=s.id
            JOIN academic_years ay ON ay.id=cs.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
            JOIN users u ON u.id=? AND u.tenant_id=s.tenant_id AND u.school_id=s.id AND u.account_status='active'
            WHERE ls.id=? AND s.id=? AND s.tenant_id=? AND ls.session_status='live' AND vc.room_scope='school'
              AND ((?='lecturer' AND t.user_id=u.id) OR ?='school_principal' OR
                (?='student' AND EXISTS(SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
                    WHERE st.user_id=u.id AND st.school_id=s.id AND st.enrollment_status='active'
                    AND e.school_id=s.id AND e.class_section_id=cs.id AND e.academic_year_id=ay.id AND e.status='approved')))
            """+(write?" FOR UPDATE OF ls":""),p.userId(),id,p.schoolId(),p.tenantId(),p.roleCode(),p.roleCode(),p.roleCode());
        if(rows.isEmpty())throw new TenantAccessException("السبورة متاحة للمخولين أثناء الحصة المباشرة فقط");
    }
    @GetMapping
    @PreAuthorize("hasAnyRole('LECTURER','STUDENT','SCHOOL_PRINCIPAL')")
    @Transactional(readOnly=true)
    public Board read(@PathVariable UUID sessionId,@AuthenticationPrincipal TaizUserPrincipal p){
        authorize(sessionId,p,false);
        var rows=db.queryForList("SELECT revision,drawing::text AS drawing FROM lesson_whiteboards WHERE session_id=?",sessionId);
        if(rows.isEmpty())return new Board(0,List.of());
        try{return new Board((Integer)rows.getFirst().get("revision"),json.readValue((String)rows.getFirst().get("drawing"),new TypeReference<List<Stroke>>(){}));}
        catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalStateException("Invalid stored board",e);}
    }
    static void validate(Update req){
        if(req==null||req.revision()<0||req.revision()==Integer.MAX_VALUE||req.strokes()==null||req.strokes().size()>300)
            throw new IllegalArgumentException("حجم السبورة غير صالح");
        int points=0;
        for(Stroke s:req.strokes()){
            if(s==null||s.color()==null||!Set.of("#0B2D5B","#111827","#B91C1C","#087568","#1D4ED8").contains(s.color())
              ||s.width()<1||s.width()>12||s.points()==null||s.points().isEmpty()||s.points().size()>1000)
                throw new IllegalArgumentException("بيانات الرسم غير صالحة");
            points+=s.points().size();
            if(points>3000)throw new IllegalArgumentException("بلغت السبورة حد الرسم؛ امسحها للمتابعة");
            for(Point v:s.points())if(v==null||v.x()<0||v.x()>1000||v.y()<0||v.y()>600)
                throw new IllegalArgumentException("إحداثيات الرسم غير صالحة");
        }
    }
    @PutMapping
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Board save(@PathVariable UUID sessionId,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Update req){
        validate(req);
        authorize(sessionId,p,true);
        int current=Optional.ofNullable(db.queryForObject("SELECT COALESCE(MAX(revision),0) FROM lesson_whiteboards WHERE session_id=?",Integer.class,sessionId)).orElse(0);
        if(current!=req.revision())throw new ResponseStatusException(HttpStatus.CONFLICT,"تغيرت السبورة؛ حدّثها قبل إعادة المحاولة");
        String encoded;
        try{encoded=json.writeValueAsString(req.strokes());}
        catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new IllegalArgumentException("تعذر ترميز الرسم");}
        db.update("""
            INSERT INTO lesson_whiteboards(session_id,revision,drawing) VALUES (?,?,CAST(? AS jsonb))
            ON CONFLICT(session_id) DO UPDATE SET revision=EXCLUDED.revision,drawing=EXCLUDED.drawing,updated_at=NOW()
            """,sessionId,current+1,encoded);
        return new Board(current+1,req.strokes());
    }
}
