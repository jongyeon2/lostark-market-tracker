import path from 'node:path'
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  build: {
    /*
      Vite 8의 기본값은 safari16.4라 iOS 15와 16 초반에서는 스크립트를 읽지 못해 빈 화면이 된다. Safari만 낮춘다.
      나머지는 Vite 8의 기본값이다.
    */
    target: ['chrome111', 'edge111', 'firefox114', 'safari15.4'],
    /*
      폰트는 절대 data URI로 인라인하지 않는다.

      Vite는 4KB(assetsInlineLimit 기본값) 미만 에셋을 자동으로 base64 data URI로 바꾼다. 폰트
      서브셋 중 작은 몇 개가 여기 걸리면서 배포 사이트에서 CSP 위반으로 차단됐다 —
      Caddyfile의 `font-src 'self'`는 `data:`를 허용하지 않는다(실측: 빌드 CSS에 data:font 4개,
      운영 콘솔 오류 4건과 일치).

      dev에서는 안 보인다: `npm run dev`는 에셋을 인라인하지 않고 CSP 헤더도 Caddy(운영)에만 있다.
      그래서 로컬은 멀쩡한데 배포만 깨졌다.

      CSP에 `data:`를 더하는 쪽이 아니라 인라인을 막는 쪽을 고른 이유: index.css가 폰트를 번들하며
      "self-host라 font-src 'self' 통과"라고 명시했다. 그 의도가 옳고, Vite의 기본값이 그걸 깬 것이다.
      보안 정책을 빌드 도구 편의에 맞춰 넓힐 이유가 없다.

      false = 인라인 금지, undefined = 나머지 에셋은 Vite 기본 동작 유지(작은 아이콘 등은 그대로 인라인).
    */
    assetsInlineLimit: (filePath) =>
      /\.(woff2?|ttf|otf|eot)$/i.test(filePath) ? false : undefined,
  },
  resolve: {
    alias: {
      // shadcn/ui 블록은 `@/...`에서 import한다. tsconfig.app.json의 paths와 항상 맞춰야 한다.
      '@': path.resolve(import.meta.dirname, './src'),
    },
  },
  server: {
    proxy: {
      // FND-02 / D-10: 브라우저는 같은 출처의 `/api/*`로 보고, Vite가 Spring 백엔드로 넘긴다.
      // VITE_API_TARGET으로 바꿀 수 있어, 보는 사람이 저장소 파일을 고치지 않고도 대상을 바꿀 수
      // 있다.
      '/api': {
        target: process.env.VITE_API_TARGET ?? 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
