// Shared export helpers; neutralize spreadsheet formulas and use explicit UTF-8.
export type Cell=string|number|null;
export function csvCell(value:Cell):string{
 if(value===null)return '""';
 if(typeof value==='number')return Number.isFinite(value)?String(value):'""';
 const safe=/^[\s\u0000-\u001f]*[=+\-@]/u.test(value)||/^[\t\r\n]/u.test(value)?"'"+value:value;
 return '"'+safe.replace(/"/g,'""')+'"';
}
export function reportCsv(rows:Cell[][]):string{
 return '\uFEFF'+rows.map(row=>row.map(csvCell).join(',')).join('\r\n');
}
export function downloadReport(rows:Cell[][],name:string){
 const url=URL.createObjectURL(new Blob([reportCsv(rows)],{type:'text/csv;charset=utf-8'}));
 const link=document.createElement('a');link.href=url;link.download=name;document.body.append(link);link.click();link.remove();
 window.setTimeout(()=>URL.revokeObjectURL(url),1000);
}
export function printReport(title:string,metadata:string[],head:string[],rows:Cell[][],summary:Cell[][],note:string){
 const win=window.open('','_blank');
 if(!win)throw new Error('تعذر فتح نافذة الطباعة؛ اسمح بالنوافذ المنبثقة لهذا الموقع.');
 win.opener=null;
 const doc=win.document;
 doc.documentElement.lang='ar';doc.documentElement.dir='rtl';doc.title=title;
 const style=doc.createElement('style');style.textContent=`
 body{font:14px Tahoma,Arial,sans-serif;color:#142c4b;padding:24px;margin:0;direction:rtl}
 header{display:flex;align-items:center;gap:16px;border-bottom:3px solid #D4AF37;padding-bottom:16px;margin-bottom:20px}
 header img{width:75px;height:65px;object-fit:contain}h1{font-size:19px}h2{font-size:20px}p{line-height:1.7}
 table{border-collapse:collapse;width:100%;margin:12px 0 24px}th,td{border:1px solid #cbd5e1;padding:8px;text-align:right;overflow-wrap:anywhere}
 th{background:#edf2f7}thead{display:table-header-group}tr{break-inside:avoid}button{padding:10px 20px;cursor:pointer}
 @page{size:A4 landscape;margin:12mm}@media print{button{display:none}body{padding:0}}
 `;doc.head.append(style);
 const add=(parent:HTMLElement,tag:string,value:string)=>{const el=doc.createElement(tag);el.textContent=value;parent.append(el);return el;};
 const header=doc.createElement('header');doc.body.append(header);
 const emblem=doc.createElement('img');emblem.src=new URL('/images/official-emblem.jpg',location.origin).href;emblem.alt='الشعار الرسمي';header.append(emblem);
 const brand=doc.createElement('div');header.append(brand);add(brand,'h1','مكتب التربية والتعليم بمحافظة تعز');add(brand,'p','الإدارة العامة للمنصة الإلكترونية');
 add(doc.body,'h2',title);metadata.forEach(v=>add(doc.body,'p',v));
 const button=add(doc.body,'button','طباعة / حفظ PDF') as HTMLButtonElement;button.onclick=()=>win.print();
 const table=(labels:string[],values:Cell[][])=>{const t=doc.createElement('table');doc.body.append(t);const h=t.createTHead().insertRow();labels.forEach(v=>add(h,'th',v));const b=t.createTBody();values.forEach(row=>{const tr=b.insertRow();row.forEach(v=>add(tr,'td',v===null?'—':String(v)));});};
 table(['المؤشر','القيمة'],summary);table(head,rows);add(doc.body,'p',note);
 add(doc.body,'p','نسخة إدارية مستخرجة من المنصة، وليست شهادة رسمية أو كشف درجات معتمداً بتوقيع.');
}
