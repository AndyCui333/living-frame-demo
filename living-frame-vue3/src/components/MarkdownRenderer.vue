<script setup lang="ts">
import { computed } from 'vue'
import MarkdownIt from 'markdown-it'
import DOMPurify from 'dompurify'
import hljs from 'highlight.js/lib/core'
import javascript from 'highlight.js/lib/languages/javascript'
import typescript from 'highlight.js/lib/languages/typescript'
import java from 'highlight.js/lib/languages/java'
import xml from 'highlight.js/lib/languages/xml'
import css from 'highlight.js/lib/languages/css'
import json from 'highlight.js/lib/languages/json'
import bash from 'highlight.js/lib/languages/bash'
import sql from 'highlight.js/lib/languages/sql'
import python from 'highlight.js/lib/languages/python'
import yaml from 'highlight.js/lib/languages/yaml'
import markdownLang from 'highlight.js/lib/languages/markdown'
import 'highlight.js/styles/github-dark.min.css'

hljs.registerLanguage('javascript', javascript)
hljs.registerLanguage('typescript', typescript)
hljs.registerLanguage('java', java)
hljs.registerLanguage('xml', xml)
hljs.registerLanguage('css', css)
hljs.registerLanguage('json', json)
hljs.registerLanguage('bash', bash)
hljs.registerLanguage('sql', sql)
hljs.registerLanguage('python', python)
hljs.registerLanguage('yaml', yaml)
hljs.registerLanguage('markdown', markdownLang)

const props = defineProps<{ content: string }>()

const LANG_ALIASES: Record<string, string> = {
  js: 'javascript',
  ts: 'typescript',
  html: 'xml',
  vue: 'xml',
  sh: 'bash',
  shell: 'bash',
  yml: 'yaml',
  md: 'markdown',
  jsonc: 'json',
  py: 'python',
}

function escapeHtml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

const markdown = new MarkdownIt({
  breaks: true,
  linkify: true,
  html: false,
  highlight(code, lang) {
    const normalized = LANG_ALIASES[lang] ?? lang
    if (lang && hljs.getLanguage(normalized)) {
      try {
        const highlighted = hljs.highlight(code, { language: normalized }).value
        return `<pre class="hljs"><code>${highlighted}</code></pre>`
      } catch {
        // 语言存在但高亮失败时退回纯文本
      }
    }
    return `<pre class="hljs"><code>${escapeHtml(code)}</code></pre>`
  },
})

const defaultLinkOpen = markdown.renderer.rules.link_open
markdown.renderer.rules.link_open = (tokens, idx, options, env, self) => {
  tokens[idx].attrSet('target', '_blank')
  tokens[idx].attrSet('rel', 'noopener noreferrer')
  return defaultLinkOpen
    ? defaultLinkOpen(tokens, idx, options, env, self)
    : self.renderToken(tokens, idx, options)
}

const html = computed(() =>
  DOMPurify.sanitize(markdown.render(props.content ?? ''), { ADD_ATTR: ['target'] }),
)
</script>

<template>
  <div class="markdown-body" v-html="html"></div>
</template>

<style scoped>
.markdown-body {
  word-break: break-word;
}

.markdown-body :deep(> :first-child) {
  margin-top: 0;
}

.markdown-body :deep(> :last-child) {
  margin-bottom: 0;
}

.markdown-body :deep(p) {
  margin: 0 0 9px;
  line-height: 1.8;
}

.markdown-body :deep(h1),
.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4) {
  margin: 16px 0 8px;
  color: #1c2536;
  font-weight: 600;
  line-height: 1.4;
}

.markdown-body :deep(h1) {
  font-size: 18px;
}

.markdown-body :deep(h2) {
  font-size: 16px;
}

.markdown-body :deep(h3) {
  font-size: 14px;
}

.markdown-body :deep(h4) {
  font-size: 13px;
}

.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  margin: 0 0 9px;
  padding-left: 20px;
}

.markdown-body :deep(li) {
  margin: 3px 0;
  line-height: 1.75;
}

.markdown-body :deep(li > p) {
  margin: 0;
}

.markdown-body :deep(strong) {
  color: #1c2536;
  font-weight: 600;
}

.markdown-body :deep(a) {
  color: #4f6bfb;
  text-decoration: none;
  border-bottom: 1px dashed rgba(79, 107, 251, 0.45);
}

.markdown-body :deep(a:hover) {
  border-bottom-style: solid;
}

.markdown-body :deep(code) {
  padding: 1px 5px;
  border-radius: 5px;
  background: #eceff6;
  color: #2f3d57;
  font-family: ui-monospace, SFMono-Regular, Consolas, 'Liberation Mono', Menlo, monospace;
  font-size: 12px;
}

.markdown-body :deep(pre) {
  margin: 10px 0;
  padding: 12px 14px;
  overflow-x: auto;
  border-radius: 10px;
  background: #161b26;
}

.markdown-body :deep(pre code) {
  padding: 0;
  background: transparent;
  color: #e6edf3;
  font-size: 12px;
  line-height: 1.65;
}

.markdown-body :deep(blockquote) {
  margin: 10px 0;
  padding: 7px 12px;
  border-left: 3px solid #c7d2fe;
  border-radius: 0 8px 8px 0;
  background: #f5f7ff;
  color: #5d6678;
}

.markdown-body :deep(blockquote > p) {
  margin: 0;
}

.markdown-body :deep(table) {
  display: block;
  width: 100%;
  margin: 10px 0;
  overflow-x: auto;
  border-collapse: collapse;
  font-size: 12px;
}

.markdown-body :deep(th),
.markdown-body :deep(td) {
  padding: 6px 10px;
  border: 1px solid #e4e8f1;
  text-align: left;
  white-space: nowrap;
}

.markdown-body :deep(th) {
  background: #f4f6fb;
  color: #3a455c;
  font-weight: 600;
}

.markdown-body :deep(tr:nth-child(even) td) {
  background: #fafbfe;
}

.markdown-body :deep(hr) {
  margin: 14px 0;
  border: none;
  border-top: 1px solid #e8ebf3;
}

.markdown-body :deep(img) {
  max-width: 100%;
  border-radius: 8px;
}
</style>