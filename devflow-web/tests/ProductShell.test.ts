import { fireEvent, render, screen } from '@testing-library/vue'
import { afterEach, describe, expect, it, vi } from 'vitest'
import ProductShell from '../src/components/ProductShell.vue'

const longProjectName = '跨研发中心超长中文项目名称用于验证窄桌面与移动端不会遮挡主要操作'
const longProjectIdentifier = 'project-2026-cross-center-delivery-governance-very-long-identifier'

describe('ProductShell', () => {
  afterEach(() => vi.unstubAllGlobals())
  it('keeps project management visible when AI is not assembled', () => {
    render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item', 'requirement'],
      capabilities: ['project-directory', 'work-item-api', 'requirement-api', 'requirement-work-item-link'], projectName: '项目', projectIdentifier: 'p' } })
    expect(screen.getByRole('heading', { name: '需求' })).toBeVisible()
    expect(screen.getAllByRole('heading', { name: '工作项' }).length).toBeGreaterThan(0)
    expect(screen.queryByRole('link', { name: '唤起 AI 协作' })).not.toBeInTheDocument()
  })
  it('shows enabled module navigation, primary action and long project context', () => {
    render(ProductShell, {
      props: {
        productVersion: '1.0.0-SNAPSHOT',
        modules: ['module-management', 'security', 'tenant', 'project', 'work-item'],
        capabilities: ['work-item-api'],
        projectName: longProjectName,
        projectIdentifier: longProjectIdentifier,
      },
    })

    expect(screen.getByRole('heading', { name: longProjectName })).toBeVisible()
    expect(screen.getByText(longProjectIdentifier)).toBeVisible()
    expect(screen.getByRole('link', { name: '新建工作项' })).toHaveAttribute('href', '#work-item-workspace')
    expect(screen.getAllByRole('link', { name: '工作项' }).length).toBeGreaterThan(0)
    expect(screen.getByRole('navigation', { name: '移动端主导航' })).toBeInTheDocument()
  })

  it('does not expose work item actions when the optional module is disabled', () => {
    render(ProductShell, {
      props: {
        productVersion: '1.0.0-SNAPSHOT',
        modules: ['module-management', 'security', 'tenant', 'project'],
        projectName: 'DevFlow 工作空间',
        projectIdentifier: 'devflow-g1',
      },
    })

    expect(screen.queryByRole('link', { name: '新建工作项' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '工作项' })).not.toBeInTheDocument()
    expect(screen.getByText('当前装配未启用工作项模块')).toBeVisible()
  })

  it('does not expose work item actions for an assembled module without its API', () => {
    render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], projectName: '项目', projectIdentifier: 'p' } })
    expect(screen.queryByRole('link', { name: '新建工作项' })).not.toBeInTheDocument()
    expect(screen.getByText('工作项模块已装配，业务接口尚未启用。')).toBeVisible()
  })

  it('exposes AI collaboration only when the AI module is assembled', async () => {
    const { rerender } = render(ProductShell, {
      props: {
        productVersion: '1.0.0-SNAPSHOT',
        modules: ['module-management', 'security', 'tenant', 'project'],
        projectName: 'DevFlow 工作空间',
        projectIdentifier: 'devflow-g1',
      },
    })

    expect(screen.queryByRole('link', { name: '唤起 AI 协作' })).not.toBeInTheDocument()

    await rerender({
      productVersion: '1.0.0-SNAPSHOT',
      modules: ['module-management', 'security', 'tenant', 'project', 'ai-copilot'],
      projectName: 'DevFlow 工作空间',
      projectIdentifier: 'devflow-g1',
    })

    expect(screen.getByRole('link', { name: '唤起 AI 协作' })).toBeVisible()
    expect(screen.getAllByRole('link', { name: 'AI 协作' }).length).toBeGreaterThan(0)
  })

  it('does not change the project header when a work item is being edited', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({ success: true, result: [{ project: { localId: 'p2' }, name: '第二项目' }] }) }))
    render(ProductShell, { props: { productVersion: 'test', modules: ['project', 'work-item'], capabilities: ['project-directory', 'work-item-api'], accessToken: 'token', projectName: '当前项目', projectIdentifier: 'p1' } })
    await fireEvent.update(screen.getByLabelText('工作项标题'), '未保存标题')
    await fireEvent.update(screen.getByLabelText('项目目录租户标识'), 'a')
    await fireEvent.click(screen.getByRole('button', { name: '查看我的项目' }))
    await fireEvent.click(await screen.findByRole('button', { name: '选择 第二项目' }))
    expect(screen.getByRole('heading', { name: '当前项目' })).toBeVisible()
    expect(screen.getByRole('alert')).toHaveTextContent('尚有未保存内容')
  })
})
