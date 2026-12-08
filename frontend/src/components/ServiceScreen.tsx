'use client';
import {useSyncExternalStore,useEffect,useRef} from 'react';
import Link from 'next/link';
import type {ReactNode,MouseEvent} from 'react';
import {EMERGENCY_UNITS} from '@/config/emergencyUnits';

const EVENT='taiz-service-navigation';
const HOME='workspace-overview';
const screens:Record<string,readonly string[]>={
 '/':['about','role-guide','project-vision','main-portals','operational-data','schools-directory','student-registration','portal-help'],
 '/dashboard/student':['my-weekly-timetable','homework','practice-learning','study-guide','education-card','lesson-videos','student-library'],
 '/dashboard/studio':['attendance-management','my-weekly-timetable','homework','practice-learning','official-exam-admin','teacher-videos','teacher-library','education-card'],
 '/dashboard/school':['school-platform','school-management','school-sections','school-timetable','school-attendance','school-enrollment','attendance-management','guardian-review','account-readiness','learning-reports','inspection-followups','official-exam-admin','school-videos','school-library'],
 '/dashboard/guardian':['guardian-children','guardian-link'],
 '/dashboard/central':['emergency-units',...EMERGENCY_UNITS.map(u=>u.id),'create-school','school-directory','platform-registry','office-admissions','account-readiness','learning-reports','inspection-followups','official-exam-admin','security-audit'],
 '/dashboard/exams':['exam-list','exam-results','exam-management'],
 '/dashboard/supervision':['inspection-new','inspection-history','inspection-followups','learning-reports'],
 '/dashboard/noc':['noc-new','noc-tickets']
};
function allowed(id:string){return id===HOME||(screens[window.location.pathname.replace(/\/$/,'')||'/']||[]).includes(id);}

function subscribe(notify:()=>void){window.addEventListener('popstate',notify);window.addEventListener('hashchange',notify);window.addEventListener(EVENT,notify);return()=>{window.removeEventListener('popstate',notify);window.removeEventListener('hashchange',notify);window.removeEventListener(EVENT,notify);};}
function current(){const p=new URLSearchParams(window.location.search);const hash=window.location.hash.slice(1);const id=hash&&allowed(hash)?hash:p.get('service')||HOME;return allowed(id)?id:HOME;}
export function useService(){return useSyncExternalStore(subscribe,current,()=>HOME);}
export function serviceHref(id:string,pathname=''){return pathname+(id===HOME?'?service=workspace-overview':'?service='+encodeURIComponent(id));}
export function openService(id:string){const url=new URL(window.location.href);url.searchParams.set('service',id);url.hash='';if(url.href!==window.location.href){window.history.pushState(null,'',url);window.dispatchEvent(new Event(EVENT));}window.scrollTo({top:0,behavior:'auto'});}
export function ServiceLink({service,children,className,onClick,active,path}:{service:string;children:ReactNode;className?:string;onClick?:()=>void;active?:boolean;path?:string}){
 const selected=useService();
 function navigate(e:MouseEvent<HTMLAnchorElement>){onClick?.();if(e.defaultPrevented||e.button!==0||e.metaKey||e.ctrlKey||e.shiftKey||e.altKey)return;if(path&&path!==window.location.pathname)return;e.preventDefault();openService(service);}
 return <Link href={serviceHref(service,path)} className={className} aria-current={(active??(selected===service&&(!path||(typeof window!=='undefined'&&window.location.pathname===path))))?'page':undefined} onClick={navigate} prefetch={false}>{children}</Link>;
}
const symbols:Record<string,string>={
 'emergency-operations':'M12 3l9 17H3z M12 9v5 M12 17v.1',
 'emergency-platforms':'M3 4h18v13H3z M8 21h8 M12 17v4 M9 8l6 3-6 3z',
 'emergency-alternatives':'M4 19V15 M9 19V11 M14 19V7 M19 19V3',
 'emergency-training':'M2 9l10-5 10 5-10 5z M6 11v7l6 3 6-3v-7',
 'emergency-evaluation':'M4 4v16h16 M8 16v-4 M12 16V8 M16 16V5',
 'emergency-units':'M12 3v5 M4 12h16 M4 12v6 M12 8v10 M20 12v6 M2 18h4v4H2z M10 18h4v4h-4z M18 18h4v4h-4z',
 'workspace-overview':'M3 12l9-8 9 8v9H3z M9 21v-7h6v7',
 'homework':'M6 3h9l3 3v15H6z M14 3v5h5 M9 12h6 M9 16h6',
 'library':'M4 4h4v16H4z M10 4h4v16h-4z M16 5l3-1 4 15-3 1z',
 'timetable':'M4 6h16v15H4z M8 3v6 M16 3v6 M4 11h16 M8 15h2 M14 15h2',
 'attendance':'M5 4h14v17H5z M8 9l2 2 4-4 M8 15h8 M8 18h6',
 'exam':'M6 4h12v17H6z M9 8h6 M9 12h6 M9 16l2 2 4-4',
 'video':'M3 6h12v12H3z M15 10l6-4v12l-6-4',
 'guardian':'M9 10a3 3 0 1 0 0-6 3 3 0 0 0 0 6 M3 20v-3a6 6 0 0 1 12 0v3 M16 5a3 3 0 0 1 0 6 M21 20v-3a5 5 0 0 0-4-5',
 'school':'M3 10l9-7 9 7 M5 9v12h14V9 M10 21v-7h4v7',
 'report':'M4 4v16h16 M8 16v-4 M12 16V8 M16 16V5',
 'inspection':'M8 4h8v3h-8z M6 5H4v16h16V5h-2 M8 12l2 2 4-4 M8 17h8',
 'noc':'M3 5h18v13H3z M8 21h8 M12 18v3 M6 12h3l2-4 3 7 2-3h2',
 'account':'M12 3l8 4v6c0 4-4 7-8 9-4-2-8-5-8-9V7z M8 12l3 3 5-6',
 'practice':'M4 5h16v14H4z M8 9h8 M8 13h5 M8 17h3',
 'study':'M4 6c3-2 5-2 8 0 3-2 5-2 8 0v13c-3-2-5-2-8 0-3-2-5-2-8 0z M12 6v13',
 'default':'M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z'
};
export function ServiceEmblem({id}:{id:string}){const key=Object.keys(symbols).find(k=>id.includes(k))||'default';return <span className="teds-screen-emblem" aria-hidden="true"><svg viewBox="0 0 64 64" fill="none"><path d="M32 2 59 17v30L32 62 5 47V17z" stroke="currentColor" strokeOpacity=".65"/><circle cx="32" cy="32" r="24" stroke="currentColor" strokeDasharray="2 4" strokeOpacity=".4"/><g transform="translate(17 17) scale(1.25)" stroke="currentColor" strokeWidth="1.55" strokeLinecap="round" strokeLinejoin="round"><path d={symbols[key]}/></g></svg></span>;}
export function WorkspaceScreen({id,title,children,always=false}:{id:string;title?:string;children:ReactNode;always?:boolean}){
 const service=useService();const visible=always||service===id;const heading=useRef<HTMLHeadingElement>(null);
 // Keep mounted forms, media sessions and in-progress work intact between service views.
 useEffect(()=>{if(visible&&id!==HOME&&title&&heading.current){heading.current.focus({preventScroll:true});if(window.matchMedia('(max-width: 1023px)').matches)heading.current.scrollIntoView({block:'start',behavior:'auto'});}},[visible,id,title]);
 return <div className="teds-screen space-y-4" data-service-screen={id} hidden={!visible}>{title&&<div className="teds-screen-banner"><ServiceEmblem id={id}/><div><p>رؤية تعز · الخدمات الرقمية</p><h2 tabIndex={-1} ref={heading}>{title}</h2></div><ServiceLink service={HOME} className="teds-screen-back">العودة إلى الخدمات</ServiceLink></div>}{children}</div>;
}
