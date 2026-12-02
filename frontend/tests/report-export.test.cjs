const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const ts=require('typescript');
const vm=require('node:vm');
const source=fs.readFileSync('src/lib/reportExport.ts','utf8');
const compiled=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2020}}).outputText;
const sandbox={exports:{}};vm.runInNewContext(compiled,sandbox);
const {csvCell,reportCsv}=sandbox.exports;
test('quotes delimiters, Arabic text, and embedded newlines',()=>{
 assert.equal(csvCell('مدرسة "تعز", أ'),'"مدرسة ""تعز"", أ"');
 assert.equal(csvCell('أ\nب'),'"أ\nب"');
 assert.equal(csvCell(null),'""');
 assert.equal(csvCell(0),'0');
});
test('neutralizes formulas even after whitespace',()=>{
 for(const value of ['=1+1',' +SUM(A1)','-1+2','@SUM(A1)','\t=1','\rtext','\ntext']){
  assert.ok(csvCell(value).startsWith('"\''));
 }
 assert.equal(csvCell(-2),'-2');
});
test('BOM and CRLF preserve Arabic import',()=>{
 assert.equal(reportCsv([['المدرسة','الطلاب'],['تعز',2]]),'\uFEFF"المدرسة","الطلاب"\r\n"تعز",2');
});
