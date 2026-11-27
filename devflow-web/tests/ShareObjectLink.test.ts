import {fireEvent,render,screen} from '@testing-library/vue'
import {expect,it} from 'vitest'
import ShareObjectLink from '../src/components/ShareObjectLink.vue'
it.each(['requirement','test-case','design-artifact'] as const)('offers a copy fallback for %s',async kind=>{render(ShareObjectLink,{props:{tenant:'t',project:'p',id:'123e4567-e89b-42d3-a456-426614174000',kind}});await fireEvent.click(screen.getByRole('button',{name:'复制链接'}));expect((await screen.findByLabelText('对象链接') as HTMLInputElement).value).toContain(`/${kind}?tenant=t`)})
