import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'

const key = 'mockround.session'
export const token = () => sessionStorage.getItem(key)
export function storeToken(value: string | null) {
  if (value) sessionStorage.setItem(key, value)
  else sessionStorage.removeItem(key)
}

export class RequestError extends Error {
  constructor(
    message: string,
    readonly status: number
  ) {
    super(message)
  }
}

export async function api<T = void>(
  url: string,
  method = 'GET',
  data?: unknown,
  signal?: AbortSignal
): Promise<T> {
  const headers = new Headers()
  const current = token()
  if (current) headers.set('Authorization', 'Bearer ' + current)
  let body: BodyInit | undefined
  if (data instanceof FormData) body = data
  else if (data !== undefined) {
    headers.set('Content-Type', 'application/json')
    body = JSON.stringify(data)
  }
  let res: Response
  try {
    res = await fetch('/api' + url, { method, body, headers, signal })
  } catch (e) {
    if (signal?.aborted) throw e
    throw new RequestError('连接中断，请检查网络并重试', 0)
  }
  if (!res.ok) {
    const error = await res.json().catch(() => ({}))
    if (res.status === 401 && current && token() === current) {
      storeToken(null)
      window.dispatchEvent(new Event('session-expired'))
    }
    throw new RequestError(
      error.message ||
        (res.status === 401
          ? '登录已过期，请重新登录'
          : res.status === 403
            ? '没有访问权限'
            : '服务暂时不可用，请稍后重试'),
      res.status
    )
  }
  if (res.headers.get('content-type')?.startsWith('audio/')) return (await res.blob()) as T
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export function notifyError(error: unknown) {
  if (error instanceof DOMException && error.name === 'AbortError') return
  ElMessage.error(error instanceof RequestError ? error.message : '未能完成操作，请稍后重试')
}

export const toast = (message: string) => ElMessage.success(message)
export const dateLabel = (value: string) => value.slice(0, 16).replace('T', ' ')
