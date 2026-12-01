import type { Metadata } from 'next';
import { Alexandria, IBM_Plex_Sans_Arabic } from 'next/font/google';
import './globals.css';

const alexandria = Alexandria({
  subsets: ['arabic'],
  weight: ['700', '800', '900'],
  variable: '--font-heading',
});

const ibmPlexArabic = IBM_Plex_Sans_Arabic({
  subsets: ['arabic'],
  weight: ['400', '500', '600', '700'],
  variable: '--font-body',
});

export const metadata: Metadata = {
  title: 'منصة التعليم الإلكتروني | مكتب التربية والتعليم - محافظة تعز',
  description: 'الجمهورية اليمنية - وزارة التربية والتعليم - مكتب التربية والتعليم بمحافظة تعز',
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="ar" dir="rtl" className={`${alexandria.variable} ${ibmPlexArabic.variable}`}>
      <body className="min-h-screen flex flex-col">
        {children}
      </body>
    </html>
  );
}
