import js from '@eslint/js'
import globals from 'globals'
import pluginVue from 'eslint-plugin-vue'
import prettier from 'eslint-config-prettier'

// 前端 lint 配置（R6-A1，施工图 §4.1.2）。
//
// 规则集选择：flat/essential 而不是 flat/recommended。
// recommended 多出的 1 万条告警几乎全是 vue/max-attributes-per-line 这类格式规则，
// 它们该由 Prettier 负责；留在 ESLint 里只会与 Prettier 打架，并把基线撑成不可维护的一份清单。
//
// 存量违规：由 .eslint-suppressions.json 冻结（`eslint src --suppress-all` 生成），
// 新代码零违规；修完一处跑 `eslint src --prune-suppressions`，且抑制条数只减不增（gate 校验）。
export default [
  {
    ignores: ['dist/**', 'node_modules/**', 'src/shared/api/generated/**']
  },
  {
    files: ['**/*.{js,mjs,cjs,vue}'],
    languageOptions: {
      ecmaVersion: 2024,
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.node
      }
    }
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/essential'],
  prettier,
  {
    rules: {
      // 页面级视图组件天然是单词名（HomeView / ChatView），本仓约定不强制多词
      'vue/multi-word-component-names': 'off',
      // 下划线前缀显式表示「有意不用」，与后端 argsIgnorePattern 习惯一致
      'no-unused-vars': [
        'error',
        {
          argsIgnorePattern: '^_',
          varsIgnorePattern: '^_',
          caughtErrorsIgnorePattern: '^_'
        }
      ]
    }
  }
]
