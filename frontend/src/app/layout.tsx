import type { Metadata } from 'next';
import './globals.css';

export const metadata: Metadata = {
  title: 'منصة التعليم الإلكتروني | مكتب التربية والتعليم - محافظة تعز',
  description: 'الجمهورية اليمنية - وزارة التربية والتعليم - مكتب التربية والتعليم بمحافظة تعز',
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="ar" dir="rtl">
      <head>
        <link rel="preconnect" href="https://fonts.googleapis.com" />
        <link rel="preconnect" href="https://fonts.gstatic.com" crossOrigin="anonymous" />
        <link
          href="https://fonts.googleapis.com/css2?family=Alexandria:wght@700;800;900&family=IBM+Plex+Sans+Arabic:wght@400;500;600;700&display=swap"
          rel="stylesheet"
        />
      </head>
      <body className="min-h-screen flex flex-col">
        {children}
      </body>
    </html>
  );
}