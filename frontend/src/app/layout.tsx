import type { Metadata } from 'next';
import './globals.css';

export const metadata: Metadata = {
  title: 'الإدارة العامة للمنصة الإلكترونية | مكتب التربية والتعليم - تعز',
  icons: { icon: '/images/taiz-digital-mark.svg' },
  description: 'الجمهورية اليمنية - وزارة التربية والتعليم - مكتب التربية والتعليم بمحافظة تعز',
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="ar" dir="rtl">
      <body className="min-h-screen flex flex-col">
        {children}
      </body>
    </html>
  );
}