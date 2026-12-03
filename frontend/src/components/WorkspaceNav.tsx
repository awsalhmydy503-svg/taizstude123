import Link from 'next/link';
export default function WorkspaceNav({title,items}:{title:string;items:[string,string][]}){
 return <section className="teds-workspace-nav" aria-label={title}><div><p className="text-xs font-bold text-[#087568]">مساحة العمل</p><h2 className="text-lg font-extrabold text-[#0B2D5B]">{title}</h2><p className="text-xs text-slate-600">انتقل مباشرة إلى الخدمة التي تحتاجها</p></div><nav className="flex flex-wrap gap-2" aria-label="اختصارات مساحة العمل">{items.map(([href,label])=><Link className="teds-shortcut" key={href} href={href}>{label}<span aria-hidden="true">←</span></Link>)}</nav></section>;
}
