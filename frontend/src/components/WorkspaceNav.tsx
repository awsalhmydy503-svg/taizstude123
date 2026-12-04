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
   <div className="teds-workspace-heading">
    <p className="teds-eyebrow text-xs font-bold">مساحة العمل</p>
    <h2 className="text-lg font-extrabold mt-1">{title}</h2>
    <p className="text-xs mt-1">دليل الخدمات والمهام</p>
   </div>
   <nav aria-label="اختصارات مساحة العمل">
    {items.map(([href,label],index)=>href.startsWith('#')?
      <a className="teds-shortcut" key={href} href={href} aria-current={current===href?'location':undefined} onClick={()=>setCurrent(href)}><span className="teds-shortcut-index" aria-hidden="true">{String(index+1).padStart(2,'0')}</span><span className="teds-shortcut-label">{label}</span><span aria-hidden="true">←</span></a>:
      <Link className="teds-shortcut" key={href} href={href}><span className="teds-shortcut-index" aria-hidden="true">{String(index+1).padStart(2,'0')}</span><span className="teds-shortcut-label">{label}</span><span aria-hidden="true">←</span></Link>)}
   </nav>
 </aside>;
}
