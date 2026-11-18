// Local demonstration only. Never deploy or use with real accounts or data.
import http from 'node:http'
import crypto from 'node:crypto'

const origin = 'http://127.0.0.1:8080'
const callback = 'http://127.0.0.1:4173/oidc-callback'
const { privateKey, publicKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 })
const jwk = { ...publicKey.export({ format: 'jwk' }), kid: 'local-test', use: 'sig', alg: 'RS256' }
const codes = new Map()
const requirements = new Map()
const runs = new Map()
const base64 = value => Buffer.from(JSON.stringify(value)).toString('base64url')
function jwt(claims, type = 'JWT') {
  const payload = `${base64({ alg: 'RS256', typ: type, kid: 'local-test' })}.${base64(claims)}`
  return `${payload}.${crypto.sign('RSA-SHA256', Buffer.from(payload), privateKey).toString('base64url')}`
}
function json(response, code, value) {
  response.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8', 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Cache-Control': 'no-store' })
  response.end(JSON.stringify(value))
}
async function body(request) {
  let data = ''
  for await (const chunk of request) {
    data += chunk
    if (data.length > 300_000) throw new Error('request too large')
  }
  return data
}
http.createServer(async (request, response) => {
  try {
    const url = new URL(request.url, origin)
    if (request.method === 'OPTIONS') {
      response.writeHead(204, { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4173', 'Access-Control-Allow-Methods': 'POST, GET, OPTIONS', 'Access-Control-Allow-Headers': 'authorization, content-type' })
      response.end(); return
    }
    if (url.pathname === '/.well-known/openid-configuration') return json(response, 200, {
      issuer: origin, authorization_endpoint: `${origin}/authorize`, token_endpoint: `${origin}/token`, jwks_uri: `${origin}/jwks`,
      response_types_supported: ['code'], subject_types_supported: ['public'], id_token_signing_alg_values_supported: ['RS256'],
      code_challenge_methods_supported: ['S256'], grant_types_supported: ['authorization_code'], token_endpoint_auth_methods_supported: ['none'],
    })
    if (url.pathname === '/jwks') return json(response, 200, { keys: [jwk] })
    if (url.pathname === '/authorize') {
      if (url.searchParams.get('redirect_uri') !== callback || url.searchParams.get('client_id') !== 'devflow-local' || url.searchParams.get('code_challenge_method') !== 'S256') return json(response, 400, { error: 'invalid_request' })
      const user = url.searchParams.get('mock_user')
      if (!user) {
        const escape = value => value.replaceAll('&', '&amp;').replaceAll('"', '&quot;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
        const fields = [...url.searchParams].map(([name, value]) => `<input type="hidden" name="${escape(name)}" value="${escape(value)}">`).join('')
        response.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' })
        response.end(`<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>本地模拟身份</title><body><main><h1>选择本地测试身份</h1><p>仅用于本机测试，不连接真实身份服务。</p><form action="/authorize" method="get">${fields}<button name="mock_user" value="local-user">项目管理员</button> <button name="mock_user" value="local-guest">跨中心受邀人</button></form></main></body></html>`); return
      }
      if (!['local-user', 'local-guest'].includes(user)) return json(response, 400, { error: 'invalid_request' })
      const code = crypto.randomUUID()
      codes.set(code, { challenge: url.searchParams.get('code_challenge'), nonce: url.searchParams.get('nonce'), user, expires: Date.now() + 60_000 })
      const next = new URL(callback)
      next.searchParams.set('code', code); next.searchParams.set('state', url.searchParams.get('state') ?? '')
      response.writeHead(302, { Location: next.toString(), 'Cache-Control': 'no-store' }); response.end(); return
    }
    if (url.pathname === '/token' && request.method === 'POST') {
      const form = new URLSearchParams(await body(request))
      const code = form.get('code'); const entry = codes.get(code); codes.delete(code)
      const challenge = crypto.createHash('sha256').update(form.get('code_verifier') ?? '').digest('base64url')
      if (!entry || entry.expires < Date.now() || entry.challenge !== challenge || form.get('redirect_uri') !== callback || form.get('client_id') !== 'devflow-local') return json(response, 400, { error: 'invalid_grant' })
      const now = Math.floor(Date.now() / 1000)
      const claims = { iss: origin, sub: entry.user, aud: 'devflow-local', iat: now, exp: now + 300 }
      return json(response, 200, { access_token: jwt({ ...claims, aud: 'devflow', client_id: 'devflow-local', jti: crypto.randomUUID() }, 'at+jwt'), token_type: 'Bearer', expires_in: 300, id_token: jwt({ ...claims, nonce: entry.nonce }) })
    }
    if (!request.headers.authorization?.startsWith('Bearer ')) return json(response, 401, {})
    if (url.pathname === '/api/v1/system/assembly') return json(response, 200, { success: true, result: { productVersion: '本地模拟', modules: ['module-management', 'security', 'tenant', 'project', 'requirement', 'ai-runtime'], capabilities: ['ai-workflow'] } })
    if (/\/requirements$/.test(url.pathname) && request.method === 'POST') {
      const value = JSON.parse(await body(request)); const result = { id: value.id, version: 1 }
      requirements.set(value.id, value); return json(response, 200, { success: true, result })
    }
    const requirementMatch = url.pathname.match(/\/requirements\/([^/]+)\/versions\/1$/)
    if (requirementMatch && request.method === 'GET') {
      const value = requirements.get(requirementMatch[1]); if (!value) return json(response, 404, {})
      return json(response, 200, { success: true, result: { ...value, version: 1 } })
    }
    if (/\/ai-runs$/.test(url.pathname) && request.method === 'POST') {
      const value = JSON.parse(await body(request)); runs.set(value.id, { id: value.id, status: 'PENDING', createdAt: new Date().toISOString(), projectPath: url.pathname, request: { skillId: value.skillId, sources: [{ type: 'requirement', id: value.requirementId, version: String(value.version) }] }, review: null })
      return json(response, 200, { success: true, result: { id: value.id, status: 'PENDING' } })
    }
    if (/\/ai-runs$/.test(url.pathname) && request.method === 'GET') return json(response, 200, { success: true, result: [...runs.values()].filter(run => run.projectPath === url.pathname).reverse().slice(0, 50) })
    const match = url.pathname.match(/\/ai-runs\/([^/]+)(?:\/(execute|reviews|recover))?$/)
    if (match) {
      const run = runs.get(match[1]); if (!run) return json(response, 404, {})
      if (match[2] === 'recover') return json(response, 200, { success: true, result: { recovered: false, run } })
      if (match[2] === 'execute') { run.status = 'SUCCEEDED'; return json(response, 200, { success: true, result: run }) }
      if (match[2] === 'reviews') {
        const value = JSON.parse(await body(request)); run.review = { revision: value.expectedRevision + 1, content: value.content, decision: value.decision }
        return json(response, 200, { success: true, result: run.review })
      }
      return json(response, 200, { success: true, result: { run, draft: '模拟建议：请补充验收范围、异常处理及用户权限。\n这是一段仅用于本地界面验收的示例内容。', review: run.review } })
    }
    json(response, 404, {})
  } catch { json(response, 400, { error: 'invalid_request' }) }
}).listen(8080, '127.0.0.1', () => process.stdout.write('本地模拟服务已启动，仅供界面验收。\n'))
