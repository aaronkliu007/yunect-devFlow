export interface AssemblyStatus {
  productVersion: string
  modules: string[]
  capabilities?: string[]
}

export interface ApiResponse<T> {
  success: boolean
  result?: T
  message?: string
}
export interface ProjectSelection { tenant: string; project: string; name: string; permissions?: string[] }
export interface PersonalTimeEntry { id: string; workItemId: { value: string }; workDate: string; hours: number; activity: string; description: string; version: number; voided: boolean }
export interface PersonalTimeEdit { entry: PersonalTimeEntry; mode: 'correct' | 'void' }
