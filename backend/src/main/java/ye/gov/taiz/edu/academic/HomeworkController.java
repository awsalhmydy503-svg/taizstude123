package ye.gov.taiz.edu.academic;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import ye.gov.taiz.edu.common.TenantAccessException;
import java.time.OffsetDateTime;
import org.springframework.http.*;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.List;
import java.util.*;

@RestController
@RequestMapping("/homework")
public class HomeworkController {
    private final JdbcTemplate db;
    private final AuditLogService audit;
    public HomeworkController(JdbcTemplate db,AuditLogService audit){this.db=db;this.audit=audit;}
    private static final String COURSE="""
        FROM courses c JOIN schools s ON s.id=c.school_id AND s.status='active'
        JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=c.academic_year_id
        JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.tenant_id=s.tenant_id AND ay.is_current
        WHERE s.id=? AND s.tenant_id=? AND c.is_active
        AND EXISTS(SELECT 1 FROM users u WHERE u.id=? AND u.school_id=s.id AND u.tenant_id=s.tenant_id AND u.account_status='active')
        """;
    private static final String TEACHER="""
        AND EXISTS(SELECT 1 FROM teacher_assignments ta JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id
          WHERE ta.course_id=c.id AND t.user_id=? AND t.id=h.teacher_id)
        """;
    private void scope(TaizUserPrincipal p,String role){
        if(p==null||p.schoolId()==null||p.tenantId()==null||!role.equals(p.roleCode()))
            throw new TenantAccessException("العملية خارج نطاق الصلاحية");
    }
    @GetMapping("/courses")
    @PreAuthorize("hasRole('LECTURER')")
    public List<Map<String,Object>> courses(@AuthenticationPrincipal TaizUserPrincipal p){
        scope(p,"lecturer");
        return db.queryForList("SELECT c.id,c.title_ar,cs.section_name "+COURSE+"""
            AND EXISTS(SELECT 1 FROM teacher_assignments ta JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id
            WHERE ta.course_id=c.id AND t.user_id=?) ORDER BY c.title_ar,cs.section_name
            """,p.schoolId(),p.tenantId(),p.userId(),p.userId());
    }
    public record Create(@NotNull UUID courseId,@NotBlank @Size(max=200) String title,
        @NotBlank @Size(max=4000) String instructions,@Min(1) @Max(100) int maxScore,@NotNull OffsetDateTime dueAt){}
    @PostMapping
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> create(@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Create req){
        scope(p,"lecturer");
        if(req.title()==null||req.title().isBlank()||req.title().length()>200||req.instructions()==null||req.instructions().isBlank()||req.instructions().length()>4000
            ||req.maxScore()<1||req.maxScore()>100||req.dueAt()==null||!req.dueAt().isAfter(OffsetDateTime.now())||req.dueAt().isAfter(OffsetDateTime.now().plusDays(180)))
            throw new IllegalArgumentException("تحقق من عنوان الواجب والتعليمات والدرجة والموعد");
        var rows=db.queryForList("SELECT c.id,t.id AS teacher_id "+COURSE.replace("WHERE s.id=?","JOIN teacher_assignments ta ON ta.course_id=c.id JOIN teachers t ON t.id=ta.teacher_id AND t.school_id=s.id WHERE s.id=?")
            +" AND t.user_id=? AND c.id=?",p.schoolId(),p.tenantId(),p.userId(),p.userId(),req.courseId());
        if(rows.isEmpty())throw new TenantAccessException("المقرر غير مسند إلى حسابك");
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO school_homework(id,course_id,teacher_id,title,instructions,max_score,due_at) VALUES (?,?,?,?,?,?,?)",
            id,req.courseId(),rows.getFirst().get("teacher_id"),req.title().trim(),req.instructions().trim(),req.maxScore(),req.dueAt());
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"HOMEWORK_CREATED","school_homework",id,"{}",null);
        return Map.of("id",id,"message_ar","تم نشر الواجب للشعبة");
    }
    private static final String HOMEWORK=COURSE.replace("FROM courses c","FROM school_homework h JOIN courses c ON c.id=h.course_id");
    private static final String STUDENT="""
        AND EXISTS(SELECT 1 FROM students st JOIN enrollments e ON e.student_id=st.id
          WHERE st.user_id=? AND st.school_id=s.id AND st.enrollment_status='active' AND e.status='approved'
          AND e.school_id=s.id AND e.academic_year_id=ay.id AND e.class_section_id=cs.id)
        """;
    @GetMapping
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    public List<Map<String,Object>> list(@AuthenticationPrincipal TaizUserPrincipal p){
        if(p!=null&&"lecturer".equals(p.roleCode())){
            scope(p,"lecturer");
            return db.queryForList("SELECT h.id,h.title,h.instructions,h.max_score,h.due_at,c.title_ar AS course_title,cs.section_name "+HOMEWORK+TEACHER+" ORDER BY h.created_at DESC LIMIT 100",p.schoolId(),p.tenantId(),p.userId(),p.userId());
        }
        scope(p,"student");
        String query=HOMEWORK.replace("WHERE s.id=?","LEFT JOIN students self ON self.user_id=? AND self.school_id=s.id LEFT JOIN homework_submissions hs ON hs.homework_id=h.id AND hs.student_id=self.id WHERE s.id=?");
        return db.queryForList("SELECT h.id,h.title,h.instructions,h.max_score,h.due_at,c.title_ar AS course_title,cs.section_name,hs.id AS submission_id,hs.answer,hs.score,hs.feedback,hs.submitted_at,hs.graded_at,hs.grade_revision,(SELECT COUNT(*) FROM homework_images hi WHERE hi.submission_id=hs.id) AS image_count "
            +query+STUDENT+" ORDER BY h.created_at DESC LIMIT 100",p.userId(),p.schoolId(),p.tenantId(),p.userId(),p.userId());
    }
    public record Answer(@NotBlank @Size(max=8000) String answer){}
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public Map<String,Object> submit(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Answer req){
        scope(p,"student");
        if(req.answer()==null||req.answer().isBlank()||req.answer().length()>8000)throw new IllegalArgumentException("أدخل إجابة صالحة");
        return persist(id,p,req.answer().trim(),List.of());
    }
    @PostMapping(value="/{id}/submit-images",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public Map<String,Object> submitImages(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,
        @RequestParam(value="answer",defaultValue="") String answer,@RequestParam("images") List<MultipartFile> files){
        scope(p,"student");
        if(answer.length()>8000||files==null||files.isEmpty()||files.size()>3)
            throw new IllegalArgumentException("أرفق من صورة إلى ثلاث صور، مع نص اختياري");
        // Check authorization before decoding and lock the school to serialize its pilot storage quota.
        if(db.queryForList("SELECT s.id "+HOMEWORK+STUDENT+" AND h.id=? AND h.due_at>NOW() FOR UPDATE OF s",
                p.schoolId(),p.tenantId(),p.userId(),p.userId(),id).isEmpty())
            throw new TenantAccessException("الواجب غير متاح أو انتهى الموعد");
        List<byte[]> images=new ArrayList<>();
        for(MultipartFile f:files)images.add(cleanImage(f));
        Long used=db.queryForObject("""
          SELECT COALESCE(SUM(octet_length(i.image_data)),0) FROM homework_images i
          JOIN homework_submissions hs ON hs.id=i.submission_id JOIN school_homework h ON h.id=hs.homework_id
          JOIN courses c ON c.id=h.course_id WHERE c.school_id=?
          """,Long.class,p.schoolId());
        if((used==null?0:used)+images.stream().mapToLong(b->b.length).sum()>250L*1024*1024)
            throw new IllegalArgumentException("بلغت المدرسة حد التخزين التجريبي للصور؛ راجع الإدارة");
        return persist(id,p,answer.trim(),images);
    }
    static byte[] cleanImage(MultipartFile f){
        if(f==null||f.isEmpty()||f.getSize()>1572864)throw new IllegalArgumentException("الحد الأقصى لكل صورة 1.5 ميجابايت");
        try(ImageInputStream in=ImageIO.createImageInputStream(f.getInputStream())){
            if(in==null)throw new IllegalArgumentException("صورة غير صالحة");
            Iterator<ImageReader> readers=ImageIO.getImageReaders(in);
            if(!readers.hasNext())throw new IllegalArgumentException("تقبل صور JPEG وPNG فقط");
            ImageReader reader=readers.next();
            try{
                String format=reader.getFormatName();
                if(!Set.of("JPEG","PNG").contains(format.toUpperCase(Locale.ROOT)))throw new IllegalArgumentException("تقبل صور JPEG وPNG فقط");
                reader.setInput(in,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<1||h<1||w>5000||h>5000||(long)w*h>12000000)throw new IllegalArgumentException("أبعاد الصورة كبيرة؛ صغّرها");
                BufferedImage src=reader.read(0);
                double scale=Math.min(1.0,2200.0/Math.max(w,h));
                BufferedImage clean=new BufferedImage(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),BufferedImage.TYPE_INT_RGB);
                Graphics2D g=clean.createGraphics();
                try{g.setColor(Color.WHITE);g.fillRect(0,0,clean.getWidth(),clean.getHeight());g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);g.drawImage(src,0,0,clean.getWidth(),clean.getHeight(),null);}finally{g.dispose();src.flush();}
                try(ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    if(!ImageIO.write(clean,"jpeg",out)||out.size()>1572864)throw new IllegalArgumentException("صغّر الصورة وحاول مجدداً");
                    return out.toByteArray();
                }finally{clean.flush();}
            }finally{reader.dispose();}
        }catch(IOException e){throw new IllegalArgumentException("تعذر قراءة الصورة");}
    }
    private Map<String,Object> persist(UUID id,TaizUserPrincipal p,String answer,List<byte[]> images){
        var rows=db.queryForList("SELECT h.id "+HOMEWORK+STUDENT+" AND h.id=? AND h.due_at>NOW() FOR UPDATE OF h",p.schoolId(),p.tenantId(),p.userId(),p.userId(),id);
        if(rows.isEmpty())throw new TenantAccessException("الواجب غير متاح أو انتهى الموعد");
        UUID submission=UUID.randomUUID();
        int n=db.update("""
          INSERT INTO homework_submissions(id,homework_id,student_id,answer)
          SELECT ?,?,id,? FROM students WHERE user_id=? AND school_id=? AND enrollment_status='active'
          ON CONFLICT(homework_id,student_id) DO NOTHING
          """,submission,id,answer,p.userId(),p.schoolId());
        if(n!=1)throw new IllegalArgumentException("تم تسليم الواجب مسبقاً");
        for(int i=0;i<images.size();i++)db.update("INSERT INTO homework_images(submission_id,image_no,image_data) VALUES (?,?,?)",submission,i+1,images.get(i));
        return Map.of("message_ar","تم تسليم الواجب","submission_id",submission);
    }
    private void requireTeacher(UUID id,TaizUserPrincipal p){
        scope(p,"lecturer");
        if(db.queryForList("SELECT h.id "+HOMEWORK+TEACHER+" AND h.id=?",p.schoolId(),p.tenantId(),p.userId(),p.userId(),id).isEmpty())
            throw new TenantAccessException("الواجب غير تابع لك");
    }
    @GetMapping("/{id}/submissions")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> submissions(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p){
        requireTeacher(id,p);
        return db.queryForList("""
            SELECT hs.id,hs.answer,hs.score,hs.feedback,hs.submitted_at,hs.grade_revision,(SELECT COUNT(*) FROM homework_images hi WHERE hi.submission_id=hs.id) AS image_count,u.full_name_ar AS student_name
            FROM homework_submissions hs JOIN students st ON st.id=hs.student_id AND st.school_id=?
            JOIN users u ON u.id=st.user_id AND u.tenant_id=? AND u.school_id=st.school_id
            WHERE hs.homework_id=? ORDER BY hs.submitted_at,hs.id LIMIT 500
            """,p.schoolId(),p.tenantId(),id);
    }
    @GetMapping("/{id}/roster")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional(readOnly=true)
    public Map<String,Object> roster(@PathVariable UUID id,@AuthenticationPrincipal TaizUserPrincipal p,
            @RequestParam(defaultValue="all") String status,@RequestParam(defaultValue="") String search,
            @RequestParam(defaultValue="0") int page){
        requireTeacher(id,p);
        if(!Set.of("all","graded","submitted","open","overdue").contains(status)||search.length()>100||page<0||page>100000)
            throw new IllegalArgumentException("تحقق من مرشحات كشف الواجب");
        String roster="""
            WITH roster AS (
              SELECT st.id AS student_id,st.student_number,u.full_name_ar AS student_name,
                     hs.id AS submission_id,hs.score,hs.submitted_at,
                     CASE WHEN hs.score IS NOT NULL THEN 'graded'
                          WHEN hs.id IS NOT NULL THEN 'submitted'
                          WHEN h.due_at<=NOW() THEN 'overdue' ELSE 'open' END AS status
              FROM school_homework h JOIN courses c ON c.id=h.course_id AND c.is_active
              JOIN schools s ON s.id=c.school_id AND s.status='active'
              JOIN academic_years ay ON ay.id=c.academic_year_id AND ay.is_current AND ay.tenant_id=s.tenant_id
              JOIN class_sections cs ON cs.id=c.class_section_id AND cs.school_id=s.id AND cs.academic_year_id=ay.id
              JOIN enrollments e ON e.class_section_id=cs.id AND e.school_id=s.id AND e.academic_year_id=ay.id
                AND e.grade_id=cs.grade_id AND e.status='approved'
                AND (e.approved_at IS NULL OR e.approved_at<=h.created_at)
              JOIN students st ON st.id=e.student_id AND st.school_id=s.id AND st.enrollment_status='active'
              JOIN users u ON u.id=st.user_id AND u.school_id=s.id AND u.tenant_id=s.tenant_id
              LEFT JOIN homework_submissions hs ON hs.homework_id=h.id AND hs.student_id=st.id
              WHERE h.id=? AND s.id=? AND s.tenant_id=?
                AND (strpos(u.full_name_ar,?)>0 OR strpos(st.student_number,?)>0 OR ?='')
            )
            """;
        Object[] args={id,p.schoolId(),p.tenantId(),search.trim(),search.trim(),search.trim()};
        var counts=db.queryForMap(roster+"""
            SELECT COUNT(*) AS total,COUNT(*) FILTER(WHERE status='graded') AS graded,
              COUNT(*) FILTER(WHERE status='submitted') AS submitted,
              COUNT(*) FILTER(WHERE status='open') AS open,
              COUNT(*) FILTER(WHERE status='overdue') AS overdue FROM roster
            """,args);
        var listArgs=new ArrayList<Object>(Arrays.asList(args));
        Collections.addAll(listArgs,status,status,page*100L);
        var rows=db.queryForList(roster+"""
            SELECT * FROM roster WHERE (?='all' OR status=?)
            ORDER BY student_name,student_id LIMIT 100 OFFSET ?
            """,listArgs.toArray());
        return Map.of("counts",counts,"rows",rows,"page",page);
    }
    public record Grade(@NotNull @Min(0) @Max(100) Integer score,@Size(max=2000) String feedback){}
    @PostMapping("/{id}/submissions/{submissionId}/grade")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> grade(@PathVariable UUID id,@PathVariable UUID submissionId,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Grade req){
        requireTeacher(id,p);
        String feedback=req.feedback()==null?"":req.feedback().trim();
        if(req.score()==null||req.score()<0||req.score()>100||feedback.length()>2000)throw new IllegalArgumentException("الدرجة أو الملاحظات غير صالحة");
        int n=db.update("""
          UPDATE homework_submissions hs SET score=?,feedback=?,graded_at=NOW(),graded_by=?,grade_revision=1
          FROM school_homework h,students st
          WHERE h.id=hs.homework_id AND st.id=hs.student_id AND st.school_id=?
          AND h.id=? AND hs.id=? AND ?<=h.max_score AND hs.score IS NULL
          """,req.score(),feedback,p.userId(),p.schoolId(),id,submissionId,req.score());
        if(n!=1)throw new IllegalArgumentException("التسليم غير متاح أو مصحح مسبقاً أو الدرجة تتجاوز الحد");
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"HOMEWORK_GRADED","homework_submissions",submissionId,"{}",null);
        return Map.of("message_ar","تم حفظ الدرجة وإتاحتها للطالب");
    }

    private void requireSubmission(UUID id,UUID submissionId,TaizUserPrincipal p){
        if(p!=null&&"lecturer".equals(p.roleCode())){
            requireTeacher(id,p);
            if(db.queryForList("""
                SELECT hs.id FROM homework_submissions hs JOIN students st ON st.id=hs.student_id AND st.school_id=?
                JOIN users u ON u.id=st.user_id AND u.tenant_id=? AND u.school_id=st.school_id
                WHERE hs.id=? AND hs.homework_id=?
                """,p.schoolId(),p.tenantId(),submissionId,id).isEmpty())throw new TenantAccessException("التسليم خارج نطاقك");
        }else{
            scope(p,"student");
            if(db.queryForList("SELECT h.id "+HOMEWORK+STUDENT+"""
                AND h.id=? AND EXISTS(SELECT 1 FROM homework_submissions hs JOIN students st ON st.id=hs.student_id
                    WHERE hs.homework_id=h.id AND hs.id=? AND st.user_id=? AND st.school_id=s.id)
                """,p.schoolId(),p.tenantId(),p.userId(),p.userId(),id,submissionId,p.userId()).isEmpty())
                throw new TenantAccessException("التسليم خارج نطاقك");
        }
    }
    @GetMapping("/{id}/submissions/{submissionId}/images/{number}")
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    @Transactional(readOnly=true)
    public ResponseEntity<byte[]> image(@PathVariable UUID id,@PathVariable UUID submissionId,@PathVariable int number,@AuthenticationPrincipal TaizUserPrincipal p){
        requireSubmission(id,submissionId,p);
        var rows=db.queryForList("SELECT image_data FROM homework_images WHERE submission_id=? AND image_no=?",submissionId,number);
        if(rows.isEmpty())return ResponseEntity.notFound().build();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options","nosniff").body((byte[])rows.getFirst().get("image_data"));
    }
    public record Revision(@NotNull @Min(0) @Max(100) Integer score,@Size(max=2000) String feedback,
        @NotBlank @Size(max=1000) String reason,@Min(1) int expectedRevision){}
    @PostMapping("/{id}/submissions/{submissionId}/revise")
    @PreAuthorize("hasRole('LECTURER')")
    @Transactional
    public Map<String,Object> revise(@PathVariable UUID id,@PathVariable UUID submissionId,@AuthenticationPrincipal TaizUserPrincipal p,@Valid @RequestBody Revision req){
        scope(p,"lecturer");
        requireSubmission(id,submissionId,p);
        String feedback=req.feedback()==null?"":req.feedback().trim();
        if(req.reason()==null||req.reason().isBlank()||req.reason().length()>1000||req.score()==null||req.score()<0||req.score()>100||feedback.length()>2000)
            throw new IllegalArgumentException("الدرجة أو سبب التعديل غير صالح");
        var rows=db.queryForList("""
            SELECT hs.score,hs.feedback,hs.grade_revision,h.max_score
            FROM homework_submissions hs JOIN school_homework h ON h.id=hs.homework_id
            WHERE hs.id=? AND h.id=? FOR UPDATE OF hs
            """,submissionId,id);
        if(rows.isEmpty())throw new IllegalArgumentException("التسليم غير متاح");
        var row=rows.getFirst();
        int revision=(Integer)row.get("grade_revision");
        if(row.get("score")==null||revision!=req.expectedRevision()||revision==Integer.MAX_VALUE||req.score()>(Integer)row.get("max_score"))
            throw new IllegalArgumentException("حدّث الدرجة أو تحقق من الحد الأقصى");
        db.update("""
            INSERT INTO homework_grade_history(submission_id,revision,previous_score,new_score,previous_feedback,new_feedback,reason,changed_by)
            VALUES (?,?,?,?,?,?,?,?)
            """,submissionId,revision+1,row.get("score"),req.score(),row.get("feedback"),feedback,req.reason().trim(),p.userId());
        db.update("UPDATE homework_submissions SET score=?,feedback=?,graded_at=NOW(),graded_by=?,grade_revision=? WHERE id=?",
            req.score(),feedback,p.userId(),revision+1,submissionId);
        audit.log(p.userId(),p.tenantId(),p.schoolId(),"HOMEWORK_GRADE_REVISED","homework_submissions",submissionId,"{}",null);
        return Map.of("message_ar","تم تعديل الدرجة وتوثيق التعديل","grade_revision",revision+1);
    }
    @GetMapping("/{id}/submissions/{submissionId}/history")
    @PreAuthorize("hasAnyRole('STUDENT','LECTURER')")
    @Transactional(readOnly=true)
    public List<Map<String,Object>> history(@PathVariable UUID id,@PathVariable UUID submissionId,@AuthenticationPrincipal TaizUserPrincipal p){
        requireSubmission(id,submissionId,p);
        return db.queryForList("SELECT revision,previous_score,new_score,previous_feedback,new_feedback,reason,changed_at FROM homework_grade_history WHERE submission_id=? ORDER BY revision DESC LIMIT 100",submissionId);
    }
}
