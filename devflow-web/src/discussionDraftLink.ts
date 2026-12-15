export type DiscussionDraftLink={tenant:string;project:string;id:string}
const uuid=/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
function segment(value:string):boolean{return !!value && value.length<=128 && value===value.trim() && value!=='.' && value!=='..' && !/[\/\\%\x00-\x1f\x7f]/.test(value)}
export function parseDiscussionDraftLink(hash:string):DiscussionDraftLink|null {
  const prefix='#/discussion-draft?';if(!hash.startsWith(prefix))return null
  const params=new URLSearchParams(hash.slice(prefix.length))
  if([...params.keys()].some(key=>!['tenant','project','id'].includes(key))||['tenant','project','id'].some(key=>params.getAll(key).length!==1))return null
  const tenant=params.get('tenant')!,project=params.get('project')!,id=params.get('id')!
  return segment(tenant)&&segment(project)&&uuid.test(id)?{tenant,project,id}:null
}
