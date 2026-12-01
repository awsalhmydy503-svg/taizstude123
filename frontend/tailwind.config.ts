import type { Config } from 'tailwindcss';

const config: Config = {
  content: ['./src/**/*.{js,ts,jsx,tsx,mdx}'],
  theme: {
    extend: {
      colors: {
        taiz: {
          primary: '#0B2D5B',
          secondary: '#12345A',
          deep: '#071E3D',
          gold: '#D4AF37',
          bg: '#F8FAFC',
          success: '#168578',
        },
      },
    },
  },
  plugins: [],
};
export default config;
