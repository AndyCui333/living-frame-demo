const DEFAULT_API_BASE = 'https://admin.livingframe.cn/api'

export function getApiBase() {
  const configured = import.meta.env.VITE_API_BASE_URL || DEFAULT_API_BASE
  return String(configured).replace(/\/+$/, '') || DEFAULT_API_BASE
}