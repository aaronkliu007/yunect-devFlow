export interface AssemblyStatus {
  productVersion: string
  modules: string[]
}

export interface ApiResponse<T> {
  success: boolean
  result?: T
  message?: string
}
