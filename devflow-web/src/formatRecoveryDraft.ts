const labels: Record<string, string> = {
  earlierDraft: '之前保留的内容', currentDraft: '当前未保存的内容',
  tenant: '组织标识', project: '项目标识', detailsItemId: '详情工作项', planItemId: '计划工作项',
  newWorkItem: '新建工作项', title: '标题', type: '类型', requestId: '请求编号',
  plan: '工作计划', priority: '优先级', startDate: '开始日期', dueDate: '结束日期',
  details: '工作项详情', reproduction: '复现步骤', expected: '期望结果', actual: '实际结果',
  assignment: '负责人调整', assignee: '负责人', issuer: '身份来源', subject: '账号', requirementLink: '需求关联', selection: '所选需求',
  comment: '评论', body: '评论内容', block: '状态说明', reason: '原因', action: '操作', itemId: '工作项编号',
  timeEntry: '工时', estimate: '工作量估算', estimatedHours: '预计小时', verification: '缺陷复测', verificationNotes: '复测说明', handoff: '复测交接', reviewer: '复测负责人', workItemId: '工作项编号', date: '工作日期', workDate: '工作日期', hours: '小时', activity: '工作类型', description: '工作内容',
  workItemReturn: '退回工作项', recipient: '接收人', recipientIssuer: '接收人身份来源', recipientSubject: '接收人账号', expectedVersion: '预期版本', expectation: '交接要求', expectedResponseBy: '期望接手日期',
  pending: '待核对的提交', id: '记录编号', value: '标识', correction: '工时更正', entry: '记录内容', entryId: '记录编号', mode: '操作', owner: '记录所属人', version: '版本', voided: '已作废',
}

/** Recovery text is copied by people, not used to authorize or replay a request. */
export function formatRecoveryDraft(raw: string): string {
  try {
    const root: unknown = JSON.parse(raw)
    const lines: string[] = []
    const render = (value: unknown, depth: number): void => {
      if (!value || typeof value !== 'object' || Array.isArray(value)) return
      for (const [key, item] of Object.entries(value)) {
        if (item === null || item === undefined || item === '') continue
        const prefix = '  '.repeat(depth); const label = labels[key] ?? key
        if (typeof item === 'object' && !Array.isArray(item)) { lines.push(`${prefix}${label}：`); render(item, depth + 1) }
        else lines.push(`${prefix}${label}：${Array.isArray(item) ? item.join('、') : String(item)}`)
      }
    }
    render(root, 0)
    return lines.join('\n') || raw
  } catch { return raw }
}
