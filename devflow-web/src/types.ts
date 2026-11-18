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
