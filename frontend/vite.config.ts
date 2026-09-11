/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react-swc'
import tailwindcss from '@tailwindcss/vite'
import path from 'path'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
  ],
  server: {
    port: 5174,
    strictPort: true,
    // Backend'e aynı origin üzerinden gidilir. Doğrudan localhost:8081'e istek
    // atıldığında tarayıcı backend'in çerezlerini üçüncü taraf sayıp JS'den
    // gizliyor; bu yüzden axios XSRF-TOKEN çerezini okuyamıyor ve CSRF korumalı
    // bütün POST istekleri 403 dönüyordu. Proxy ile çerezler birinci taraf olur.
    proxy: {
      '/api': {
        target: 'http://localhost:8081',
        changeOrigin: false,
      },
    },
  },
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },
  // T-063B / S-026: İstemci bileşen testleri (Vitest + Testing Library).
  // Testler gerçek ağa çıkmaz; API katmanı her testte sahteyle değiştirilir (IST-08 §1.1).
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
  },
})
