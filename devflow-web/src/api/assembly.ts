import type { ApiResponse, AssemblyStatus } from '../types'

export class AssemblyError extends Error {
  constructor(readonly status: number) { super(`assembly request failed with status ${status}`) }
}

export async function loadAssemblyStatus(signal?: AbortSignal, accessToken?: string): Promise<AssemblyStatus> {
  const response = await fetch('/api/v1/system/assembly', {
    headers: { Accept: 'application/json', ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}) },
    signal,
  })
  if (!response.ok) {
    throw new AssemblyError(response.status)
  }

  const payload = await response.json() as ApiResponse<AssemblyStatus>
  if (!payload.success || !payload.result) {
    throw new Error(payload.message || 'assembly response is incomplete')
  }
  if (!Array.isArray(payload.result.modules) || typeof payload.result.productVersion !== 'string') {
    throw new Error('assembly response has an invalid shape')
  }
  return payload.result
}
