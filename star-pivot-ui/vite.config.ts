import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import path from 'path'
import { fileURLToPath } from 'url'
import viteCompression from 'vite-plugin-compression'
import Components from 'unplugin-vue-components/vite'
import AutoImport from 'unplugin-auto-import/vite'
import ElementPlus from 'unplugin-element-plus/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import tailwindcss from '@tailwindcss/vite'
// import { visualizer } from 'rollup-plugin-visualizer'

export default ({ mode }: { mode: string }) => {
  const root = process.cwd()
  const env = loadEnv(mode, root)
  const {
    VITE_VERSION,
    VITE_PORT,
    VITE_BASE_URL,
    VITE_API_URL,
    VITE_API_PROXY_URL,
    VITE_MALL_PROXY_URL
  } = env

  console.log(`🚀 API_URL = ${VITE_API_URL}`)
  console.log(`🚀 VERSION = ${VITE_VERSION}`)

  const API_VERSION_PREFIX = '/api/v1'

  /** 兼容 VITE_API_URL=/ 或未走 normalize 的裸 /api 请求 */
  const legacyApiVersionRewrite = (path: string) => {
    if (/^\/api\/v\d+\//.test(path)) return path
    return path.replace(/^\/api\//, `${API_VERSION_PREFIX}/`)
  }

  const devProxy: Record<string, import('vite').ProxyOptions> = {}

  // 商城 API 可直连 starpivot-mall（网关未重启 / 无 mall 路由时启用）
  if (VITE_MALL_PROXY_URL) {
    devProxy[`${API_VERSION_PREFIX}/mall`] = {
      target: VITE_MALL_PROXY_URL,
      changeOrigin: true
    }
    devProxy[`${API_VERSION_PREFIX}/portal`] = {
      target: VITE_MALL_PROXY_URL,
      changeOrigin: true
    }
    console.log(`🚀 MALL_PROXY = ${VITE_MALL_PROXY_URL}`)
  }

  // 主路径：与生产 VITE_API_URL=/api/v1 一致，无需 rewrite
  devProxy[API_VERSION_PREFIX] = {
    target: VITE_API_PROXY_URL,
    changeOrigin: true
  }

  // 兜底：iframe / 旧配置仍发 /api/xxx 时补 v1
  devProxy['/api'] = {
    target: VITE_API_PROXY_URL,
    changeOrigin: true,
    rewrite: legacyApiVersionRewrite
  }

  return defineConfig({
    define: {
      __APP_VERSION__: JSON.stringify(VITE_VERSION)
    },
    base: VITE_BASE_URL,
    server: {
      port: Number(VITE_PORT),
      proxy: devProxy,
      host: true
    },
    // 路径别名
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
        '@views': resolvePath('src/views'),
        '@imgs': resolvePath('src/assets/images'),
        '@icons': resolvePath('src/assets/icons'),
        '@utils': resolvePath('src/utils'),
        '@stores': resolvePath('src/store'),
        '@styles': resolvePath('src/assets/styles')
      }
    },
    build: {
      target: 'es2015',
      outDir: 'dist',
      // 代码分割配置
      chunkSizeWarningLimit: 2000, // 单个chunk大小警告阈值（KB）
      // 压缩配置：使用 Vite 8 内置的 oxc 压缩器
      // 不要改回 terser：terser 5.46 压缩 vue-draggable-plus 产物时会丢弃对象声明
      // 但保留对它的引用，导致运行时 Uncaught ReferenceError: xxx_mounted is not defined
      minify: 'oxc',
      // 动态导入变量配置
      dynamicImportVarsOptions: {
        warnOnError: true,
        exclude: [],
        include: ['src/views/**/*.vue'] // 仅对视图文件启用动态导入
      },
      // 代码分割策略优化
      rollupOptions: {
        output: {
          // oxc 压缩细节：生产环境去除 console 与 debugger
          minify: {
            compress: {
              dropConsole: true,
              dropDebugger: true
            },
            mangle: true
          },
          // Vite 8 / Rolldown 要求 manualChunks 为函数
          manualChunks(id) {
            if (!id.includes('node_modules')) {
              return
            }
            if (id.includes('vue') || id.includes('vue-router') || id.includes('pinia')) {
              return 'vue-vendor'
            }
            if (id.includes('element-plus')) {
              return 'element-plus'
            }
            if (id.includes('echarts')) {
              return 'echarts'
            }
            if (id.includes('axios') || id.includes('@vueuse/core')) {
              return 'utils'
            }
          }
        }
      }
    },
    plugins: [
      vue(),
      // Tailwind CSS 4.x 插件（必须在其他插件之前）
      tailwindcss(),
      // 自动按需导入 API
      AutoImport({
        imports: ['vue', 'vue-router', 'pinia', '@vueuse/core'],
        dts: 'src/types/import/auto-imports.d.ts',
        resolvers: [ElementPlusResolver()],
        eslintrc: {
          enabled: true,
          filepath: './.auto-import.json',
          globalsPropValue: true
        }
      }),
      // 自动按需导入组件
      Components({
        dts: 'src/types/import/components.d.ts',
        resolvers: [ElementPlusResolver()]
      }),
      // 按需定制主题配置
      ElementPlus({
        useSource: true
      }),
      // 压缩
      viteCompression({
        verbose: false, // 是否在控制台输出压缩结果
        disable: false, // 是否禁用
        algorithm: 'gzip', // 压缩算法
        ext: '.gz', // 压缩后的文件名后缀
        threshold: 10240, // 只有大小大于该值的资源会被处理 10240B = 10KB
        deleteOriginFile: false // 压缩后是否删除原文件
      })
      // vueDevTools()
      // 打包分析
      // visualizer({
      //   open: true,
      //   gzipSize: true,
      //   brotliSize: true,
      //   filename: 'dist/stats.html' // 分析图生成的文件名及路径
      // }),
    ],
    // 依赖预构建：避免运行时重复请求与转换，提升首次加载速度
    optimizeDeps: {
      include: [
        'echarts/core',
        'echarts/charts',
        'echarts/components',
        'echarts/renderers',
        'xlsx',
        'xgplayer',
        'crypto-js',
        'file-saver',
        'vue-img-cutter',
        'element-plus/es',
        'element-plus/es/components/*/style/css',
        'element-plus/es/components/*/style/index'
      ]
    },
    css: {
      preprocessorOptions: {
        // sass variable and mixin
        scss: {
          additionalData: (content, filename) => {
            const normalizedPath = filename.replace(/\\/g, '/')
            // 跳过 node_modules，避免 Element Plus 源码中 $badge 等变量重复定义
            if (normalizedPath.includes('/node_modules/')) {
              return content
            }
            return `@use "@styles/core/el-light.scss" as *;\n@use "@styles/core/mixin.scss" as *;\n${content}`
          }
        }
      },
      postcss: {
        plugins: [
          {
            postcssPlugin: 'internal:charset-removal',
            AtRule: {
              charset: (atRule) => {
                if (atRule.name === 'charset') {
                  atRule.remove()
                }
              }
            }
          }
        ]
      }
    }
  })
}

function resolvePath(paths: string) {
  return path.resolve(process.cwd(), paths)
}
