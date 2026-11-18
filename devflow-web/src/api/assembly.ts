import type { ApiResponse, AssemblyStatus } from '../types'

export async function loadAssemblyStatus(signal?: AbortSignal): Promise<AssemblyStatus> {
  const response = await fetch('/api/v1/system/assembly', {
    headers: { Accept: 'application/json' },
    signal,
  })
  if (!response.ok) {
    throw new Error(`assembly request failed with status ${response.status}`)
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
