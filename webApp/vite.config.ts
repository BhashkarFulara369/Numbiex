import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { fileURLToPath } from 'node:url';

const sharedLogicModule = fileURLToPath(new URL('../sharedLogic/build/dist/js/productionLibrary/sharedLogic.mjs', import.meta.url));

export default defineConfig({
  root: '.',
  plugins: [react()],
  resolve: { alias: { '@numbiex/shared-logic': sharedLogicModule } },
  build: {
    outDir: 'dist',
    emptyOutDir: true,
  },
  server: { port: 8080 },
});
