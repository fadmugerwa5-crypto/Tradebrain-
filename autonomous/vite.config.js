import { defineConfig } from 'vite';

// './' keeps every asset path relative, so the same bundle runs inside the Android APK
// and from a local file in the desktop app.
export default defineConfig({
  base: './',
  build: { outDir: 'dist', chunkSizeWarningLimit: 1200 }
});
