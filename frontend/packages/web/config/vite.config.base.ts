import vue from '@vitejs/plugin-vue';
import vueJsx from '@vitejs/plugin-vue-jsx';
import { resolve } from 'path';
import AutoImport from 'unplugin-auto-import/vite';
import { defineConfig } from 'vite';
import { createSvgIconsPlugin } from 'vite-plugin-svg-icons';
import vueSetupExtend from 'vite-plugin-vue-setup-extend';
import svgLoader from 'vite-svg-loader';

// 没有 name 属性的组件无需让插件再编译一次 <script setup>。
const setupExtend = vueSetupExtend();
if (typeof setupExtend.transform === 'function') {
  setupExtend.transform = {
    filter: { id: /\.vue$/, code: /\sname\s*=/ },
    handler: setupExtend.transform,
  };
}

const svgIcons = createSvgIconsPlugin({
  iconDirs: [resolve(process.cwd(), 'src/assets/svg'), resolve(process.cwd(), 'public/images')],
  symbolId: 'icon-[name]',
});

// 插件每次 load 都会扫描图标目录，只对它提供的两个虚拟模块执行。
if (typeof svgIcons.load === 'function') {
  svgIcons.load = {
    filter: { id: /virtual:svg-icons-(?:register|names)$/ },
    handler: svgIcons.load,
  };
}

export default defineConfig({
  plugins: [
    vue(),
    vueJsx(),
    setupExtend,
    svgLoader({ svgoConfig: {} }),
    svgIcons,
    AutoImport({
      include: [
        /\.[tj]sx?$/, // .ts, .tsx, .js, .jsx
        /\.vue$/,
        /\.vue\?vue/, // .vue
        /\.md$/, // .md
      ],
      imports: ['vue'],
      dts: 'src/auto-import.d.ts',
      eslintrc: {
        enabled: true, // <-- this
      },
    }),
  ],
  resolve: {
    alias: [
      {
        find: '@locale',
        replacement: resolve(__dirname, '../src/locale'),
      },
      {
        find: '@',
        replacement: resolve(__dirname, '../src'),
      },
      {
        find: 'vue-i18n',
        replacement: 'vue-i18n/dist/vue-i18n.esm-bundler.js', // 解决 vue-i18n 依赖包报错
      },
      {
        find: 'vue',
        replacement: 'vue/dist/vue.esm-bundler.js', // compile template
      },
    ],
    extensions: ['.ts', '.js', '.jsx', '.tsx', '.json', '.vue'],
  },
  define: {
    'process.env': {},
    // 定义特性标志
    '__VUE_OPTIONS_API__': true,
    '__VUE_PROD_DEVTOOLS__': false,
    // 设置hydration不匹配详细信息的标志
    '__VUE_PROD_HYDRATION_MISMATCH_DETAILS__': true,
  },
  css: {
    preprocessorOptions: {
      less: {
        modifyVars: {
          hack: `true; @import (reference) "${resolve('src/assets/style/var.less')}";`,
        },
        javascriptEnabled: true,
      },
    },
  },
});
