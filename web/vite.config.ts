import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { VitePWA } from 'vite-plugin-pwa'
import tailwindcss from '@tailwindcss/vite'

// https://vite.dev/config/
export default defineConfig({
  server: {
    host: true,  // listen on 0.0.0.0 so Docker port-forwarding reaches the dev server
    port: 5173,
    proxy: {
      // Forward /api/** to the API container so the browser sees same-origin requests.
      // Same-origin means Set-Cookie from register is stored and sent on refresh —
      // no credentials: 'include' needed on regular calls, no CORS preflight for API routes.
      '/api': {
        target: 'http://api:8080',
        changeOrigin: false,
      },
    },
  },
  plugins: [
    tailwindcss(),
    react(),
    VitePWA({
      // 'prompt' — user is shown a UI prompt before SW update applies.
      // Avoids silent mid-session reloads that can interrupt auth flows.
      registerType: 'prompt',
      injectRegister: 'auto',
      manifest: {
        name: 'Pagamepobre',
        short_name: 'Pagamepobre',
        description: 'Divide gastos sin trackers',
        lang: 'es',
        theme_color: '#0f172a',
        background_color: '#f8fafc',
        // standalone keeps the native app feel; documented choice over minimal-ui
        display: 'standalone',
        start_url: '/',
        icons: [
          { src: '/icons/pwa-192x192.png', sizes: '192x192', type: 'image/png' },
          { src: '/icons/pwa-512x512.png', sizes: '512x512', type: 'image/png', purpose: 'any maskable' },
        ],
      },
      workbox: {
        // Precache the Vite build output (JS/CSS/static assets).
        // No runtime caching rules — authenticated API responses must
        // always go to the network (Epic 6 handles offline queue).
        globPatterns: ['**/*.{js,css,html,ico,png,svg,woff2}'],
        runtimeCaching: [],
        navigateFallback: null,
      },
    }),
  ],
})
