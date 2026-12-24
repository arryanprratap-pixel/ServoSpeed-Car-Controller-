import { defineConfig } from 'vite';

export default defineConfig({
  base: '/',
  publicDir: 'web-public',
  build: {
    outDir: 'dist',
    emptyOutDir: true,
    assetsInlineLimit: 4096,
  },
  server: {
    host: true,
    port: 5173,
  },
});
