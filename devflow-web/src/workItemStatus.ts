export type KnownWorkItemStatus = 'TODO' | 'IN_PROGRESS' | 'BLOCKED' | 'READY_FOR_TEST' | 'DONE'

export function knownWorkItemStatus(value: unknown): value is KnownWorkItemStatus {
  return typeof value === 'string' && ['TODO', 'IN_PROGRESS', 'BLOCKED', 'READY_FOR_TEST', 'DONE'].includes(value)
}
