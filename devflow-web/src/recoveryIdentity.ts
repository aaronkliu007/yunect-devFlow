export type RecoveryIdentity={issuer:string;subject:string}
const localIssuer='https://devflow.local.invalid'
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export function recoveryIdentity(token:string):RecoveryIdentity|null {
 try {
  if (/^[A-Za-z0-9_-]{43}$/.test(token)) {
   if(sessionStorage.getItem('devflow:local-token')!==token)return null
   const identity=JSON.parse(sessionStorage.getItem('devflow:local-identity')||'null') as RecoveryIdentity|null
   return identity?.issuer===localIssuer && uuid.test(identity.subject)?identity:null
  }
  const part=token.split('.')[1];if(!part)return null
  const value=JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(part.replace(/-/g,'+').replace(/_/g,'/')),x=>x.charCodeAt(0))))
  return typeof value.iss==='string' && value.iss && typeof value.sub==='string' && value.sub ? {issuer:value.iss,subject:value.sub}:null
 } catch{return null}
}
