import { UserManager, WebStorageStateStore } from 'oidc-client-ts'

export function createIdentityClient(): UserManager | null {
  const authority = import.meta.env.VITE_OIDC_AUTHORITY as string | undefined
  const clientId = import.meta.env.VITE_OIDC_CLIENT_ID as string | undefined
  if (!authority && !clientId) return null
  if (!authority || !clientId) throw new Error('身份服务配置不完整')
  const url = new URL(authority)
  const isLocal = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
  if (url.protocol !== 'https:' && !(isLocal && url.protocol === 'http:')) throw new Error('身份服务地址必须使用 HTTPS')
  if (url.username || url.password || url.search || url.hash) throw new Error('身份服务地址无效')
  return new UserManager({
    authority: url.toString(),
    client_id: clientId,
    redirect_uri: `${window.location.origin}/oidc-callback`,
    response_type: 'code',
    scope: (import.meta.env.VITE_OIDC_SCOPE as string | undefined) || 'openid profile',
    automaticSilentRenew: false,
    loadUserInfo: false,
    stateStore: new WebStorageStateStore({ store: window.sessionStorage }),
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  })
}
