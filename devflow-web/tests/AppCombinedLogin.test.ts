import {fireEvent,render,screen,waitFor} from '@testing-library/vue'
import {afterEach,beforeEach,expect,it,vi} from 'vitest'
import {defineComponent,h} from 'vue'

const mocks=vi.hoisted(()=>({getUser:vi.fn(),removeUser:vi.fn(),signinRedirect:vi.fn(),signinRedirectCallback:vi.fn(),create:vi.fn()}))
vi.mock('../src/auth',()=>({createIdentityClient:mocks.create}))
vi.mock('../src/components/ProductShell.vue',()=>({default:defineComponent({props:['accessToken','showLogout'],setup:props=>()=>h('div',{'data-testid':'workspace'},`${props.accessToken}|${props.showLogout}`)})}))
import App from '../src/App.vue'

beforeEach(()=>{vi.stubEnv('VITE_LOCAL_AUTH','true');sessionStorage.clear();history.replaceState(null,'','/');mocks.create.mockReturnValue(mocks);mocks.getUser.mockResolvedValue(null);mocks.removeUser.mockResolvedValue(undefined);mocks.signinRedirect.mockResolvedValue(undefined);mocks.signinRedirectCallback.mockResolvedValue(undefined)})
afterEach(()=>{vi.unstubAllGlobals();vi.unstubAllEnvs();vi.resetAllMocks();sessionStorage.clear();history.replaceState(null,'','/')})
const assembly={success:true,result:{productVersion:'test',modules:[],capabilities:[]}}

it('offers both methods and permits local sign-in even if identity cleanup is unavailable',async()=>{
 const token='a'.repeat(43);mocks.removeUser.mockReturnValue(new Promise(()=>{}));vi.stubGlobal('fetch',vi.fn(async(input:RequestInfo|URL)=>String(input).endsWith('/local-auth/login')?{ok:true,json:async()=>({token})}:String(input).endsWith('/local-auth/me')?{ok:true,json:async()=>({issuer:'https://devflow.local.invalid',subject:'123e4567-e89b-42d3-a456-426614174000'})}:{ok:true,json:async()=>assembly}));
 render(App);expect(await screen.findByRole('button',{name:'统一身份登录'})).toBeVisible();await fireEvent.update(screen.getByLabelText('账号'),'alice');await fireEvent.update(screen.getByLabelText('密码'),'password');await fireEvent.click(screen.getByRole('button',{name:'登录'}));expect(await screen.findByTestId('workspace')).toHaveTextContent(`${token}|true`);expect(sessionStorage.getItem('devflow:local-token')).toBe(token)
})
it('does not let broken optional identity configuration prevent local login',async()=>{
 mocks.create.mockImplementation(()=>{throw new Error('bad identity config')});render(App);expect(await screen.findByLabelText('账号')).toBeVisible();expect(screen.queryByRole('button',{name:'统一身份登录'})).not.toBeInTheDocument()
})
it('keeps local login available when the identity redirect fails',async()=>{
 mocks.signinRedirect.mockRejectedValue(new Error('offline'));render(App);await fireEvent.click(await screen.findByRole('button',{name:'统一身份登录'}));expect(await screen.findByRole('alert')).toHaveTextContent('使用本地账号登录');expect(screen.getByLabelText('账号')).toBeVisible()
})
it('does not wait indefinitely for optional identity state before showing local login',async()=>{
 mocks.getUser.mockReturnValue(new Promise(()=>{}));render(App);expect(await screen.findByLabelText('账号',{}, {timeout:3000})).toBeVisible()
},5000)
it('does not silently switch to an old identity session after local sign-out',async()=>{
 sessionStorage.setItem('devflow:auth-choice','local');mocks.getUser.mockResolvedValue({access_token:'old-oidc',expired:false});render(App);expect(await screen.findByLabelText('账号')).toBeVisible();expect(screen.queryByTestId('workspace')).not.toBeInTheDocument();expect(mocks.getUser).not.toHaveBeenCalled()
})
it('uses the identity callback even when a local session was previously stored',async()=>{
 sessionStorage.setItem('devflow:local-token','a'.repeat(43));history.replaceState(null,'','/oidc-callback?code=one');mocks.getUser.mockResolvedValue({access_token:'oidc-token',expired:false});vi.stubGlobal('fetch',vi.fn().mockResolvedValue({ok:true,json:async()=>assembly}));render(App);expect(await screen.findByTestId('workspace')).toHaveTextContent('oidc-token|false');expect(mocks.signinRedirectCallback).toHaveBeenCalledTimes(1);await waitFor(()=>expect(sessionStorage.getItem('devflow:local-token')).toBeNull())
})
