package ye.gov.taiz.edu.auth;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.*;
import java.text.Normalizer;
import java.util.*;
import java.util.zip.ZipInputStream;

final class RosterWorkbook {
    static final int MAX_ROWS=500, MAX_BYTES=1024*1024;
    record Entry(String username,String fullNameAr,String normalizedName){}
    private RosterWorkbook(){}
    static String normalize(String value){
        return Normalizer.normalize(value,Normalizer.Form.NFKC)
            .replaceAll("[\\p{M}\\u0640]","").replaceAll("[أإآٱ]","ا")
            .replace('ى','ي').replaceAll("(?U)\\s+"," ").strip();
    }
    static List<Entry> read(byte[] bytes){
        if(bytes.length==0||bytes.length>MAX_BYTES)throw new IllegalArgumentException("حجم الكشف يجب ألا يتجاوز 1 ميجابايت");
        // Bound expanded archive size before constructing the workbook.
        try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))){
            long total=0;int entries=0;byte[] buffer=new byte[8192];var names=new HashSet<String>();
            for(var item=zip.getNextEntry();item!=null;item=zip.getNextEntry()){
                if(++entries>128||!names.add(item.getName()))throw new IllegalArgumentException("بنية ملف Excel غير مقبولة");
                int n;while((n=zip.read(buffer))!=-1){total+=n;if(total>12L*1024*1024)throw new IllegalArgumentException("ملف Excel بعد فك الضغط كبير جداً");}
                zip.closeEntry();
            }
            if(entries==0)throw new IllegalArgumentException("اختر ملف XLSX صالحاً");
        }catch(IOException e){throw new IllegalArgumentException("تعذر قراءة ملف Excel");}
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(bytes))){
            if(book.getNumberOfSheets()!=1)throw new IllegalArgumentException("استخدم ورقة واحدة فقط");
            Sheet sheet=book.getSheetAt(0);
            if(sheet.getLastRowNum()>MAX_ROWS)throw new IllegalArgumentException("الحد الأقصى 500 سجل في الكشف");
            Row header=sheet.getRow(0);
            if(header==null||!"اسم المستخدم".equals(cell(header,0))||!"الاسم الكامل".equals(cell(header,1))||extra(header))
                throw new IllegalArgumentException("استخدم نموذج الكشف: اسم المستخدم، الاسم الكامل");
            List<Entry> entries=new ArrayList<>();Set<String> seen=new HashSet<>();
            for(int i=1;i<=sheet.getLastRowNum();i++){
                Row row=sheet.getRow(i);if(row==null)continue;
                String username=cell(row,0),name=cell(row,1);
                if(extra(row))throw new IllegalArgumentException("أعمدة إضافية غير مسموحة في الصف "+(i+1));
                if(username.isEmpty()&&name.isEmpty())continue;
                String normalized=normalize(name);
                if(username.isEmpty()||username.length()>128||username.chars().anyMatch(c->Character.isWhitespace(c)||Character.isISOControl(c))||
                    name.length()>250||normalized.isEmpty()||normalized.length()>250||name.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException("بيانات ناقصة أو غير صالحة في الصف "+(i+1));
                if(!seen.add(username))throw new IllegalArgumentException("اسم مستخدم مكرر في الصف "+(i+1));
                entries.add(new Entry(username,name,normalized));
            }
            if(entries.isEmpty())throw new IllegalArgumentException("الكشف فارغ");
            return List.copyOf(entries);
        }catch(IllegalArgumentException e){throw e;}
        catch(Exception e){throw new IllegalArgumentException("تعذر قراءة كشف XLSX صالح");}
    }
    private static boolean extra(Row row){
        for(Cell c:row)if(c.getColumnIndex()>1&&c.getCellType()!=CellType.BLANK)return true;
        return false;
    }
    private static String cell(Row row,int index){
        Cell c=row.getCell(index);
        if(c==null||c.getCellType()==CellType.BLANK)return "";
        if(c.getCellType()!=CellType.STRING)throw new IllegalArgumentException("نسّق الخلايا كنص؛ الصيغ والأرقام غير مقبولة");
        return c.getStringCellValue().strip();
    }
    static byte[] template(){
        try(var book=new XSSFWorkbook();var out=new ByteArrayOutputStream()){
            Sheet sheet=book.createSheet("الكشف");sheet.setRightToLeft(true);
            Row header=sheet.createRow(0);header.createCell(0).setCellValue("اسم المستخدم");header.createCell(1).setCellValue("الاسم الكامل");
            CellStyle text=book.createCellStyle();text.setDataFormat(book.createDataFormat().getFormat("@"));
            sheet.setDefaultColumnStyle(0,text);sheet.setDefaultColumnStyle(1,text);
            sheet.setColumnWidth(0,30*256);sheet.setColumnWidth(1,48*256);sheet.createFreezePane(0,1);
            book.write(out);return out.toByteArray();
        }catch(IOException e){throw new IllegalStateException("تعذر إعداد النموذج");}
    }
}
