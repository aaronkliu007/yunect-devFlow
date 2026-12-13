import type { ApiResponse } from '../types'

export class WorkflowError extends Error {
  constructor(readonly status: number) {
    super(status === 401 ? '登录已失效，请重新登录。' : status === 403 ? '当前账号无权访问该项目或资料。' :
      status === 409 ? '内容已被更新或确认，请重新打开后再操作。' : status === 423 ? '工时周期已锁定，请联系项目工时管理人员。' :
      '服务暂不可用，请稍后再试。')
  }
}

export async function workflowRequest<T>(token: string, path: string, method = 'GET', body?: unknown, signal?: AbortSignal): Promise<T> {
  if (!token || !path.startsWith('/api/v1/')) throw new WorkflowError(401)
  let response: Response
  try {
    response = await fetch(path, {
      method,
      ...(signal ? { signal } : {}),
      headers: { Accept: 'application/json', Authorization: `Bearer ${token}`, ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    })
  } catch { throw new WorkflowError(0) }
  if (!response.ok) throw new WorkflowError(response.status)
  const payload = await response.json() as ApiResponse<T>
  if (!payload.success || payload.result === undefined) throw new WorkflowError(0)
  return payload.result
}
