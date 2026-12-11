// Page-lifetime fallback for requests that could not be written to sessionStorage.
const requests = new Map<string, string>()
function warnBeforeLeaving(event: BeforeUnloadEvent): void { event.preventDefault(); event.returnValue = true }
function updateLeaveWarning(): void {
  if (typeof window === 'undefined') return
  if (requests.size) window.addEventListener('beforeunload', warnBeforeLeaving)
  else window.removeEventListener('beforeunload', warnBeforeLeaving)
}
export function getQuickStatus(key: string): string | null { return requests.get(key) ?? null }
export function setQuickStatus(key: string, value: string): void { requests.set(key, value); updateLeaveWarning() }
export function deleteQuickStatus(key: string): void { requests.delete(key); updateLeaveWarning() }
export function quickStatusKeys(): string[] { return [...requests.keys()] }
export function clearQuickStatuses(): void { requests.clear(); updateLeaveWarning() }
