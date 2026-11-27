export type WorkItemLink = { tenant: string; project: string; id: string }
export type ObjectKind = 'work-item'|'requirement'|'test-case'|'design-artifact'
export type ObjectLink = WorkItemLink & {kind:ObjectKind}
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export function parseObjectLink(hash:string):ObjectLink|null {
 const match=/^#\/(work-item|requirement|test-case|design-artifact)\?/.exec(hash);if(!match)return null
 const params=new URLSearchParams(hash.slice(match[0].length));if([...params.keys()].some(key=>!['tenant','project','id'].includes(key))||['tenant','project','id'].some(key=>params.getAll(key).length!==1))return null
 const tenant=params.get('tenant')!,project=params.get('project')!,id=params.get('id')!
 if(!tenant||!project||tenant.length>128||project.length>128||tenant!==tenant.trim()||project!==project.trim()||!uuid.test(id))return null
 return {kind:match[1] as ObjectKind,tenant,project,id}
}
export function parseWorkItemLink(hash:string):WorkItemLink|null {const value=parseObjectLink(hash);return value?.kind==='work-item'?{tenant:value.tenant,project:value.project,id:value.id}:null}
export function objectLink(base:string,kind:ObjectKind,tenant:string,project:string,id:string):string {const params=new URLSearchParams({tenant,project,id}),hash=`#/${kind}?${params}`;if(!parseObjectLink(hash))throw new Error('invalid object link');const url=new URL(base);url.search='';url.hash=hash;return url.toString()}
export function workItemLink(base:string,tenant:string,project:string,id:string):string{return objectLink(base,'work-item',tenant,project,id)}
