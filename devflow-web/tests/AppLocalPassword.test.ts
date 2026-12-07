import {fireEvent,render,screen} from '@testing-library/vue'
import {afterEach,expect,it,vi} from 'vitest'
import {defineComponent,h} from 'vue'
vi.mock('../src/components/ProductShell.vue',()=>({default:defineComponent({emits:['password-changed'],setup:(_,{emit})=>()=>h('button',{onClick:()=>emit('password-changed')},'完成改密')})}))
import App from '../src/App.vue'
afterEach(()=>{vi.unstubAllGlobals();vi.unstubAllEnvs();sessionStorage.clear()})
it('clears the local session and asks for login after changing the password',async()=>{
 vi.stubEnv('VITE_LOCAL_AUTH','true');sessionStorage.setItem('devflow:local-token','a'.repeat(43))
 vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>({success:true,result:{productVersion:'test',modules:[],capabilities:[]}})}))
 render(App);await fireEvent.click(await screen.findByRole('button',{name:'完成改密'}))
 expect(await screen.findByText('密码已修改，请重新登录。')).toBeVisible()
 expect(sessionStorage.getItem('devflow:local-token')).toBeNull();expect(screen.getByRole('button',{name:'登录'})).toBeVisible()
})
