'use client';

import Link from 'next/link';
import {ServiceLink,useService} from './ServiceScreen';
import { useEffect, useId, useRef, useState } from 'react';
import { usePathname } from 'next/navigation';

const glyphs: Record<string, string> = {
 'emergency-operations':'M12 3l9 17H3z M12 9v5 M12 17v.1',
 'emergency-platforms':'M3 4h18v13H3z M8 21h8 M12 17v4 M9 8l6 3-6 3z',
 'emergency-alternatives':'M4 19V15 M9 19V11 M14 19V7 M19 19V3',
 'emergency-training':'M2 9l10-5 10 5-10 5z M6 11v7l6 3 6-3v-7',
 'emergency-evaluation':'M4 4v16h16 M8 16v-4 M12 16V8 M16 16V5',
 'emergency-units':'M12 3v5 M4 12h16 M4 12v6 M12 8v10 M20 12v6 M2 18h4v4H2z M10 18h4v4h-4z M18 18h4v4h-4z',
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
  login:'M13 4h7v16h-7 M3 12h12 M11 8l4 4-4 4',
  info:'M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20 M12 11v6 M12 7v.2',
  enrollment:'M5 3h11l3 3v15H5z M15 3v5h4 M9 14h6 M12 11v6',
  support:'M4 12v-2a8 8 0 0 1 16 0v2 M4 12h3v6H4z M17 12h3v6h-3z M20 18c0 3-4 3-8 3',
  audit:'M5 3h14v18H5z M8 8h8 M8 12h8 M8 16h5',
  inspection:'M8 4h8v3h-8z M6 5H4v16h16V5h-2 M8 12l2 2 4-4 M8 17h8',
  monitoring:'M3 5h18v13H3z M8 21h8 M12 18v3 M6 12h3l2-4 3 7 2-3h2',
  default:'M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z'
};
function iconFor(href:string){
  const unit=href.replace(/^#/,'');if(unit.startsWith('emergency-')&&Object.prototype.hasOwnProperty.call(glyphs,unit))return unit;
  if(href==='/login')return 'login';
  if(/about/.test(href))return 'info';
  if(/registration|enrollment|create-school/.test(href))return 'enrollment';
  if(/security-audit/.test(href))return 'audit';
  if(/inspection/.test(href))return 'inspection';
  if(/noc-overview/.test(href))return 'monitoring';
  if(/noc-/.test(href))return 'support';
  if(/published-results/.test(href))return 'report';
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
  const service=useService();
  const hash='#'+service;
  const [query,setQuery]=useState('');
  const [expanded,setExpanded]=useState(true);
  const [favorites,setFavorites]=useState<string[]>([]);
  const [favoritesOnly,setFavoritesOnly]=useState(false);
  const storageKey='taiz_ui_favorites:'+pathname;
  useEffect(()=>{setFavoritesOnly(false);try{const saved:unknown=JSON.parse(localStorage.getItem(storageKey)||'[]');setFavorites(Array.isArray(saved)?saved.filter((v):v is string=>typeof v==='string'):[]);}catch{setFavorites([]);}},[storageKey]);
  function toggleFavorite(href:string){const next=favorites.includes(href)?favorites.filter(v=>v!==href):[...favorites,href];setFavorites(next);try{localStorage.setItem(storageKey,JSON.stringify(next));}catch{/* Preferences remain available for this view. */}}
  const [layout,setLayout]=useState<'grid'|'list'>('grid');
  const panelId=useId();
  const drawerTitle=useId();
  const drawerRef=useRef<HTMLDialogElement>(null);
  const drawerTrigger=useRef<HTMLButtonElement>(null);
  const searchId=useId();
  const normalize=(value:string)=>value.normalize('NFKC').replace(/[\u064B-\u065F\u0670\u0640]/g,'').replace(/[أإآ]/g,'ا').replace(/ى/g,'ي').toLocaleLowerCase('ar').trim();
  const validFavorites=items.filter(([href])=>favorites.includes(href));
  const visible=items.filter(([href,label])=>(!favoritesOnly||favorites.includes(href))&&normalize(label).includes(normalize(query))).sort(([a],[b])=>Number(favorites.includes(b))-Number(favorites.includes(a)));

  return <section className="teds-workspace-nav teds-service-hub" aria-label={title}>
    <div className="teds-service-heading teds-service-toolbar"><div>
      <span className="teds-service-eyebrow">مساحة العمل · الخدمات الرقمية</span>
      <h2>{title}</h2>
      <p>اختر الخدمة لفتح شاشتها مباشرة.</p>
    </div><div className="teds-service-controls"><button type="button" className="teds-view-control" aria-pressed={favoritesOnly} onClick={()=>setFavoritesOnly(v=>!v)}>المفضلة ({validFavorites.length})</button><button ref={drawerTrigger} type="button" className="teds-view-control" aria-haspopup="dialog" onClick={()=>drawerRef.current?.showModal()}>القائمة الجانبية</button><button type="button" className="teds-view-control" aria-pressed={layout==='list'} onClick={()=>setLayout(v=>v==='grid'?'list':'grid')}>{layout==='list'?'عرض البطاقات':'عرض القائمة'}</button><button type="button" className="teds-view-control" aria-controls={panelId} aria-expanded={expanded} onClick={()=>setExpanded(v=>!v)}>{expanded?'طي الخدمات':'إظهار الخدمات'}</button></div></div>
    <div id={panelId} hidden={!expanded} className="teds-service-body">
    {items.length>=5&&<div className="teds-service-search"><label htmlFor={searchId}>البحث في الخدمات</label><div className="teds-service-search-field"><svg aria-hidden="true" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" strokeWidth="1.7"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m15.5 15.5 5 5"/></svg><input id={searchId} type="search" value={query} onChange={e=>setQuery(e.target.value)} placeholder="ابحث باسم الخدمة"/>{query&&<button type="button" onClick={()=>setQuery('')} aria-label="مسح البحث">×</button>}</div><p aria-live="polite" className="teds-service-count">{visible.length} من {items.length} خدمات</p></div>}
    <nav className={'teds-service-grid'+(layout==='list'?' teds-service-list':'')} aria-label="اختصارات مساحة العمل">
      {visible.map(([href,label])=>{
        const active=href.startsWith('#')?hash===href:pathname===href;
        const children=<><span className="teds-service-icon" aria-hidden="true"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" strokeWidth="1.65" strokeLinecap="round" strokeLinejoin="round"><path d={glyphs[iconFor(href)]}/></svg></span><span className="teds-service-label">{label}</span><span className="teds-service-arrow" aria-hidden="true">←</span></>;
        return <div className="teds-service-entry" key={href}>{href.startsWith('#')?<ServiceLink className="teds-shortcut teds-service-tile" service={href.slice(1)} active={active}>{children}</ServiceLink>:<Link className="teds-shortcut teds-service-tile" href={href} prefetch={false} aria-current={active?'page':undefined}>{children}</Link>}<button className="teds-favorite-button" type="button" aria-pressed={favorites.includes(href)} aria-label={(favorites.includes(href)?'إزالة من المفضلة: ':'إضافة إلى المفضلة: ')+label} onClick={()=>toggleFavorite(href)}><svg width="19" height="19" viewBox="0 0 24 24" aria-hidden="true" fill={favorites.includes(href)?'currentColor':'none'} stroke="currentColor" strokeWidth="1.5"><path d="m12 3 2.8 5.7 6.3.9-4.5 4.4 1.1 6.3-5.7-3-5.7 3 1.1-6.3L2.9 9.6l6.3-.9z"/></svg></button></div>;
      })}
    </nav>
    {visible.length===0&&<p className="teds-service-empty" role="status">{favoritesOnly?'لا توجد خدمات مفضلة مطابقة. أوقف تصفية المفضلة لتثبيت خدمات أخرى.':'لا توجد خدمة مطابقة. جرّب كلمة أخرى أو امسح البحث.'}</p>}
    </div>
    <dialog ref={drawerRef} className="teds-service-drawer" aria-labelledby={drawerTitle} onClose={()=>drawerTrigger.current?.focus()}>
      <div className="teds-drawer-header"><img src="/images/taiz-digital-mark.svg" alt="" width="52" height="52"/><div><p>رؤية تعز · الخدمات</p><h2 id={drawerTitle}>{title}</h2></div><button type="button" className="teds-display-button" aria-label="إغلاق القائمة الجانبية" onClick={()=>drawerRef.current?.close()}>×</button></div>
      <nav aria-label="القائمة الجانبية للخدمات" className="teds-drawer-links">{items.map(([href,label])=>{const current=href.startsWith('#')?hash===href:pathname===href;const body=<><svg aria-hidden="true" viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.65" strokeLinecap="round" strokeLinejoin="round"><path d={glyphs[iconFor(href)]}/></svg><span>{label}</span><span aria-hidden="true">←</span></>;return href.startsWith('#')?<ServiceLink key={href} service={href.slice(1)} active={current} onClick={()=>drawerRef.current?.close()}>{body}</ServiceLink>:<Link key={href} href={href} aria-current={current?'page':undefined} onClick={()=>drawerRef.current?.close()}>{body}</Link>;})}</nav>
    </dialog>
  </section>;
}
