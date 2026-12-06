'use client';

import Link from 'next/link';
import { useEffect, useState } from 'react';
import { usePathname } from 'next/navigation';

const glyphs: Record<string, string> = {
  homework:'M6 3h9l3 3v15H6z M14 3v5h5 M9 12h6 M9 16h6',
  practice:'M4 5h16v14H4z M8 9h8 M8 13h5 M8 17h3',
  study:'M4 6c3-2 5-2 8 0 3-2 5-2 8 0v13c-3-2-5-2-8 0-3-2-5-2-8 0z M12 6v13',
  video:'M3 6h12v12H3z M15 10l6-4v12l-6-4',
  library:'M4 4h4v16H4z M10 4h4v16h-4z M16 5l3-1 4 15-3 1z',
  school:'M3 10l9-7 9 7 M5 9v12h14V9 M10 21v-7h4v7',
  report:'M4 4v16h16 M8 16v-4 M12 16V8 M16 16V5',
  guardian:'M9 10a3 3 0 1 0 0-6 3 3 0 0 0 0 6 M3 20v-3a6 6 0 0 1 12 0v3 M16 5a3 3 0 0 1 0 6 M21 20v-3a5 5 0 0 0-4-5',
  calendar:'M4 6h16v15H4z M8 3v6 M16 3v6 M4 11h16 M8 15h2 M14 15h2',
  account:'M12 3l8 4v6c0 4-4 7-8 9-4-2-8-5-8-9V7z M8 12l3 3 5-6',
  exam:'M6 4h12v17H6z M9 8h6 M9 12h6 M9 16l2 2 4-4',
  default:'M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z'
};
function iconFor(href:string){
  if(/video|studio|live/.test(href))return 'video';
  if(/homework/.test(href))return 'homework';
  if(/practice/.test(href))return 'practice';
  if(/study/.test(href))return 'study';
  if(/library/.test(href))return 'library';
  if(/report/.test(href))return 'report';
  if(/guardian/.test(href))return 'guardian';
  if(/timetable/.test(href))return 'calendar';
  if(/account/.test(href))return 'account';
  if(/exam/.test(href))return 'exam';
  if(/school|registry/.test(href))return 'school';
  return 'default';
}

export default function WorkspaceNav({title,items}:{title:string;items:[string,string][]}){
  const pathname=usePathname();
  const [hash,setHash]=useState('');
  useEffect(()=>{
    const sync=()=>setHash(window.location.hash);
    sync(); window.addEventListener('hashchange',sync);
    return()=>window.removeEventListener('hashchange',sync);
  },[pathname]);
  return <section className="teds-workspace-nav teds-service-hub" aria-label={title}>
    <div className="teds-service-heading">
      <span className="teds-service-eyebrow">مساحة العمل · الخدمات الرقمية</span>
      <h2>{title}</h2>
      <p>اختر الخدمة للانتقال مباشرة إلى قسمها.</p>
    </div>
    <nav className="teds-service-grid" aria-label="اختصارات مساحة العمل">
      {items.map(([href,label])=>{
        const active=href.startsWith('#')?hash===href:pathname===href;
        const children=<><span className="teds-service-icon" aria-hidden="true"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" strokeWidth="1.65" strokeLinecap="round" strokeLinejoin="round"><path d={glyphs[iconFor(href)]}/></svg></span><span className="teds-service-label">{label}</span><span className="teds-service-arrow" aria-hidden="true">←</span></>;
        return href.startsWith('#')?<a className="teds-shortcut teds-service-tile" key={href} href={href} aria-current={active?'location':undefined}>{children}</a>:<Link className="teds-shortcut teds-service-tile" key={href} href={href} aria-current={active?'page':undefined}>{children}</Link>;
      })}
    </nav>
  </section>;
}
