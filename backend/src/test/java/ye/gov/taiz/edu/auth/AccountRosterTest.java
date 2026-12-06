package ye.gov.taiz.edu.auth;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import ye.gov.taiz.edu.audit.AuditLogService;
import ye.gov.taiz.edu.common.TenantAccessException;
import ye.gov.taiz.edu.security.ActiveRoleService;
import ye.gov.taiz.edu.security.TaizUserPrincipal;
import java.io.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountRosterTest {
    private static byte[] workbook(boolean duplicate, boolean formula) throws IOException {
        try(var book=new XSSFWorkbook();var out=new ByteArrayOutputStream()){
            var sheet=book.createSheet();
            var header=sheet.createRow(0);
            header.createCell(0).setCellValue("اسم المستخدم");
            header.createCell(1).setCellValue("الاسم الكامل");
            var row=sheet.createRow(1);
            row.createCell(0).setCellValue("000123");
            if(formula)row.createCell(1).setCellFormula("1+1");
            else row.createCell(1).setCellValue("أَحمد  علي");
            if(duplicate){
                var second=sheet.createRow(2);
                second.createCell(0).setCellValue("000123");
                second.createCell(1).setCellValue("اسم مختلف");
            }
            book.write(out);return out.toByteArray();
        }
    }
    @Test void parsesTextAndRetainsLeadingZeros() throws Exception {
        var entries=RosterWorkbook.read(workbook(false,false));
        assertEquals(1,entries.size());
        assertEquals("000123",entries.getFirst().username());
        assertEquals("احمد علي",entries.getFirst().normalizedName());
    }
    @Test void rejectsDuplicateAndFormulaAndOversize() throws Exception {
        assertThrows(IllegalArgumentException.class,()->RosterWorkbook.read(workbook(true,false)));
        assertThrows(IllegalArgumentException.class,()->RosterWorkbook.read(workbook(false,true)));
        assertThrows(IllegalArgumentException.class,()->RosterWorkbook.read(new byte[RosterWorkbook.MAX_BYTES+1]));
        assertThrows(IllegalArgumentException.class,()->RosterWorkbook.read(new byte[]{1,2,3}));
    }
    @Test void templateHasExpectedColumns() throws Exception {
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(RosterWorkbook.template()))){
            assertEquals(1,book.getNumberOfSheets());
            assertEquals("اسم المستخدم",book.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            assertEquals("الاسم الكامل",book.getSheetAt(0).getRow(0).getCell(1).getStringCellValue());
        }
    }
    @Test void schoolPrincipalCannotReviewOfficeOrPrincipalRoles() {
        var db=mock(JdbcTemplate.class);
        var active=mock(ActiveRoleService.class);
        var audit=mock(AuditLogService.class);
        var principal=new TaizUserPrincipal(UUID.randomUUID(),"synthetic","اختبار","school_principal",UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        when(active.isActive(principal)).thenReturn(true);
        var controller=new AccountRosterController(db,active,audit);
        assertThrows(TenantAccessException.class,()->controller.list(principal,"governorate_admin",principal.tenantId(),0,""));
        assertThrows(TenantAccessException.class,()->controller.list(principal,"school_principal",principal.schoolId(),0,""));
        verifyNoInteractions(db,audit);
    }
    @Test void inactiveAdministratorCannotReadOrReview() {
        var db=mock(JdbcTemplate.class);
        var active=mock(ActiveRoleService.class);
        var audit=mock(AuditLogService.class);
        var principal=new TaizUserPrincipal(UUID.randomUUID(),"synthetic","اختبار","governorate_admin",UUID.randomUUID(),null,null);
        var controller=new AccountRosterController(db,active,audit);
        assertThrows(TenantAccessException.class,()->controller.options(principal));
        assertThrows(TenantAccessException.class,()->controller.review(principal,"central_ops",principal.tenantId(),new AccountRosterController.Review(UUID.randomUUID(),"synthetic",true)));
        verifyNoInteractions(db,audit);
    }
}
