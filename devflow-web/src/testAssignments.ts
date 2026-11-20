import type { ProjectSelection } from './types'
export type TestAssignment = { id: string; caseId: string; caseVersion: number; title: string; dueDate: string | null; status: string; assigneeIssuer?: string; assigneeSubject?: string; outcome?: string | null; executionId?: string | null; blockReason?: string | null }
export type PersonalTestOpen = { project: ProjectSelection; assignment: TestAssignment }
