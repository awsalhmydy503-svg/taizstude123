'use client';

import { useEffect, useState } from 'react';
import MinisterialHeader from '@/components/MinisterialHeader';
import { apiFetch } from '@/lib/api';

interface NocDashboardData {
  sla_availability_pct: number;
  planned_servers_total: number;
  active_live_rooms: number;
  servers: {
    id: string;
    hostname: string;
    server_role: string;
    datacenter: string;
    status: string;
    cpu_pct: number;
    ram_pct: number;
    network_mbps: number;
  }[];
  incidents: {
    id: string;
    severity: string;
    service_layer: string;
    summary_ar: string;
    opened_at: string;
    resolved: boolean;
  }[];
  backups: {
    id: string;
    target_service: string;
    backup_type: string;
    completed_at: string;
    restore_verified: boolean;
  }[];
}

interface SupportTicket {
  id: string;
  school_name_ar: string;
  category: string;
  priority: string;
  subject_ar: string;
  status: string;
}

export default function NocSocDashboardPage() {
  const [data, setData] = useState<NocDashboardData | null>(null);
  const [tickets, setTickets] = useState<SupportTicket[]>([]);
  const [priority, setPriority] = useState('P3');
  const [category, setCategory] = useState('streaming_quality');
  const [subjectAr, setSubjectAr] = useState('');
  const [msg, setMsg] = useState<string | null>(null);

  async function loadAll() {
    try {
      const [nocData, ticketList] = await Promise.all([
        apiFetch<NocDashboardData>('/ops/dashboard'),
        apiFetch<SupportTicket[]>('/support-tickets'),
      ]);
      setData(nocData);
      setTickets(ticketList);
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'يرجى تسجيل الدخول بحساب مهندس التشغيل (noc.engineer)');
    }
  }

  useEffect(() => {
    loadAll();
  }, []);

  async function handleCreateTicket(e: React.FormEvent) {
    e.preventDefault();
    try {
      const res = await apiFetch<{ message_ar: string }>('/support-tickets', {
        method: 'POST',
        body: JSON.stringify({ category, priority, subjectAr }),
      });
      setMsg(res.message_ar);
      setSubjectAr('');
      loadAll();
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'تعذر فتح البلاغ الفني');
    }
  }

  return (
    <div className="flex-1 flex flex-col">
      <MinisterialHeader />
      <main id="main-content" className="max-w-7xl w-full mx-auto px-4 py-8 space-y-6">
        {/* Dark NOC/SOC Executive Panel */}
        <section className="rounded-2xl bg-gradient-to-l from-[#07172E] to-[#0D2447] text-white p-6 border-2 border-[#D4AF37] shadow-xl space-y-6">
          <div className="flex flex-wrap justify-between items-center gap-4 border-b border-white/15 pb-4">
            <div>
              <span className="text-xs font-bold text-[#E8C95A]">الفصل 14 و 21 • مركز عمليات الشبكات والأمن السيبراني</span>
              <h2 className="text-2xl font-extrabold mt-1">لوحة المراقبة والتوافر — مركز بيانات تعز</h2>
            </div>
            <div className="flex gap-3">
              <div className="bg-white/10 px-4 py-2 rounded-xl border border-[#168578] text-center">
                <div className="text-xs text-slate-300">التوافر (SLA)</div>
                <div className="text-xl font-extrabold text-emerald-300">{data?.sla_availability_pct || 99.4}%</div>
              </div>
              <div className="bg-white/10 px-4 py-2 rounded-xl border border-[#D4AF37] text-center">
                <div className="text-xs text-slate-300">الخوادم التخطيطية</div>
                <div className="text-xl font-extrabold text-[#E8C95A]">{data?.planned_servers_total || 40}</div>
              </div>
              <div className="bg-white/10 px-4 py-2 rounded-xl border border-sky-400 text-center">
                <div className="text-xs text-slate-300">قاعات البث النشطة</div>
                <div className="text-xl font-extrabold text-sky-300">{data?.active_live_rooms ?? 2}</div>
              </div>
            </div>
          </div>

          {msg && (
            <div className="p-3 rounded-lg bg-amber-500/20 border border-amber-400 text-amber-100 text-sm font-bold">
              {msg}
            </div>
          )}

          {/* Server Cluster Table */}
          <div className="overflow-x-auto rounded-xl border border-white/15">
            <table className="w-full text-xs text-right">
              <thead className="bg-[#0B2D5B] text-[#E8C95A]">
                <tr>
                  <th className="p-3">المضيف (Hostname)</th>
                  <th className="p-3">الفئة الوظيفية</th>
                  <th className="p-3">CPU</th>
                  <th className="p-3">RAM</th>
                  <th className="p-3">الشبكة</th>
                  <th className="p-3">الحالة</th>
                </tr>
              </thead>
              <tbody>
                {data?.servers.map((srv) => (
                  <tr key={srv.id} className="border-b border-white/10 bg-white/5">
                    <td className="p-3 font-mono">{srv.hostname}</td>
                    <td className="p-3 font-bold">{srv.server_role}</td>
                    <td className="p-3 text-sky-300 font-bold">{srv.cpu_pct}%</td>
                    <td className="p-3 text-amber-300 font-bold">{srv.ram_pct}%</td>
                    <td className="p-3 text-emerald-300 font-bold">{srv.network_mbps} Mbps</td>
                    <td className="p-3">
                      <span className="px-2 py-0.5 rounded-full bg-emerald-500/20 text-emerald-300 font-bold">
                        ● {srv.status}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {/* Verified Encrypted Backups (Chapter 21) */}
          <div className="grid md:grid-cols-3 gap-3">
            {data?.backups.map((b) => (
              <div key={b.id} className="p-3.5 rounded-xl bg-white/10 border border-white/15 text-xs space-y-1">
                <div className="font-bold text-[#E8C95A]">{b.target_service}</div>
                <div className="text-slate-300">النوع: {b.backup_type}</div>
                <div className="text-emerald-300 font-bold">
                  {b.restore_verified ? '✓ تم التحقق من إمكانية الاستعادة' : 'قيد الفحص'}
                </div>
              </div>
            ))}
          </div>
        </section>

        {/* Open Support Ticket (P1-P4) & Tickets Queue */}
        <section className="grid md:grid-cols-2 gap-6">
          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
            <h3 className="text-base font-extrabold text-[#0B2D5B]">🎫 فتح بلاغ دعم فني أو حادث تشغيلي (P1–P4)</h3>
            <form onSubmit={handleCreateTicket} className="space-y-3">
              <div className="grid grid-cols-2 gap-3">
                <select value={priority} onChange={(e) => setPriority(e.target.value)} className="border rounded-lg px-3 py-2 text-sm font-bold">
                  <option value="P1">P1 — توقف واسع أو خطر أمني</option>
                  <option value="P2">P2 — تعطل خدمة رئيسية</option>
                  <option value="P3">P3 — خلل محدود مع بديل</option>
                  <option value="P4">P4 — طلب خدمة أو تحسين</option>
                </select>
                <select value={category} onChange={(e) => setCategory(e.target.value)} className="border rounded-lg px-3 py-2 text-sm">
                  <option value="streaming_quality">البث المباشر وCDN</option>
                  <option value="school_network">اتصال المدرسة</option>
                  <option value="exam_session">جلسات الاختبار</option>
                  <option value="account_access">الصلاحيات والحسابات</option>
                </select>
              </div>
              <input
                type="text"
                required
                value={subjectAr}
                onChange={(e) => setSubjectAr(e.target.value)}
                placeholder="وصف البلاغ الفني أو الحادث..."
                className="w-full border rounded-lg px-3 py-2 text-sm"
              />
              <button type="submit" className="w-full py-2.5 rounded-lg bg-[#0B2D5B] text-white font-extrabold text-sm">
                إرسال البلاغ لفريق العمليات
              </button>
            </form>
          </div>

          <div className="bg-white rounded-xl border border-slate-200 p-6 shadow-sm space-y-3">
            <h3 className="text-base font-extrabold text-[#0B2D5B]">سجل التذاكر والبلاغات ({tickets.length})</h3>
            <div className="space-y-2 max-h-60 overflow-y-auto">
              {tickets.map((t) => (
                <div key={t.id} className="p-3 rounded-lg bg-slate-50 border text-xs space-y-1">
                  <div className="flex justify-between font-bold">
                    <span className="text-[#0B2D5B]">{t.school_name_ar}</span>
                    <span className="px-2 py-0.5 rounded bg-amber-100 text-amber-900">{t.priority} • {t.status}</span>
                  </div>
                  <div className="text-slate-700">{t.subject_ar}</div>
                </div>
              ))}
            </div>
          </div>
        </section>
      </main>
    </div>
  );
}
