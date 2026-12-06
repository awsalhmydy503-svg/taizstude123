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
      <head>
        <link rel="preconnect" href="https://fonts.googleapis.com" />
        <link rel="preconnect" href="https://fonts.gstatic.com" crossOrigin="anonymous" />
        <link
          href="https://fonts.googleapis.com/css2?family=IBM+Plex+Sans+Arabic:wght@400;500;600;700&family=Tajawal:wght@400;500;700;800;900&display=swap"
          rel="stylesheet"
        />
      </head>
      <body className="min-h-screen flex flex-col">
        {children}
      </body>
    </html>
  );
}