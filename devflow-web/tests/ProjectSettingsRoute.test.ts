import { render, screen, within } from '@testing-library/vue'
import { afterEach, expect, it, vi } from 'vitest'
import ProductShell from '../src/components/ProductShell.vue'
const base={productVersion:'test',modules:['project','work-item'],projectName:'示例',projectIdentifier:'p',accessToken:'token'}
afterEach(()=>{vi.unstubAllGlobals();history.replaceState(null,'',location.pathname)})
it('asks for a project when a settings link is opened without a current project',()=>{
 history.replaceState(null,'','#/project-settings')
 render(ProductShell,{props:{...base,capabilities:['project-directory','work-item-api','work-item-workflow-configuration']}})
 expect(screen.getByRole('heading',{name:'先选择一个项目'})).toBeVisible();expect(within(screen.getByRole('main')).getByRole('button',{name:'选择项目'})).toBeVisible()
})
it('explains that settings are unavailable when the capability is disabled',()=>{
 history.replaceState(null,'','#/project-settings')
 render(ProductShell,{props:{...base,capabilities:['project-directory','work-item-api']}})
 expect(screen.getByText('当前页面不可用')).toBeVisible()
})
it('recognizes repository settings when that is the only available settings capability',()=>{
 history.replaceState(null,'','#/project-settings')
 render(ProductShell,{props:{...base,capabilities:['project-directory','work-item-api','project-repository-catalog']}})
 expect(screen.getByRole('heading',{name:'先选择一个项目'})).toBeVisible();expect(screen.queryByText('当前页面不可用')).not.toBeInTheDocument()
})
