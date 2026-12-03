'use client';
import {useEffect,useState} from 'react';
import Link from 'next/link';

export default function WorkspaceNav({title,items}:{title:string;items:[string,string][]}) {
 const [current,setCurrent]=useState('');
 useEffect(()=>{
  const read=()=>setCurrent(window.location.hash||'#workspace-overview');
  read();window.addEventListener('hashchange',read);
  return ()=>window.removeEventListener('hashchange',read);
 },[]);
 return <aside className="teds-workspace-nav" aria-label={title}>
   <div className="border-b border-slate-200 pb-3">
    <p className="text-xs font-bold text-[#087568]">مساحة العمل</p>
    <h2 className="text-lg font-extrabold text-[#0B2D5B] mt-1">{title}</h2>
    <p className="text-xs text-slate-600 mt-1">دليل الخدمات والمهام</p>
   </div>
   <nav aria-label="اختصارات مساحة العمل">
    {items.map(([href,label])=>href.startsWith('#')?
      <a className="teds-shortcut" key={href} href={href} aria-current={current===href?'location':undefined} onClick={()=>setCurrent(href)}>{label}<span aria-hidden="true">←</span></a>:
      <Link className="teds-shortcut" key={href} href={href}>{label}<span aria-hidden="true">←</span></Link>)}
   </nav>
 </aside>;
}
