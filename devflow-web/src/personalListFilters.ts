import { computed, ref, type Ref } from 'vue'

type Project = { tenant:string; project:string; name:string }
type ProjectEntry = { project:Project }

/** Match text fragments and equivalent identifiers with different leading-zero widths. */
export function matchesPersonalKeyword(text:string, keyword:string, identifier?:string):boolean {
  const value=text.toLocaleLowerCase(), term=keyword.trim().toLocaleLowerCase()
  if(!term || value.includes(term))return true
  const code=(identifier ?? '').toLocaleLowerCase()
  if(!code)return false
  if(/^\d+$/.test(term)) {
    const fragment=term.replace(/^0+(?=\d)/,'')
    return [...code.matchAll(/\b(?:req|task|bug|case|design)-(\d+)\b/g)].some(identifier=>identifier[1]!.replace(/^0+(?=\d)/,'').includes(fragment))
  }
  const query=/^(req|task|bug|case|design)-(\d+)$/i.exec(term)
  if(!query)return code.includes(term)
  const canonical=(digits:string)=>digits.replace(/^0+(?=\d)/,'')
  const identifiers=code.matchAll(/\b(req|task|bug|case|design)-(\d+)\b/g)
  for(const identifier of identifiers) {
    if(identifier[1]===query[1] && canonical(identifier[2]!).includes(canonical(query[2]!)))return true
  }
  return false
}

/** Filters only the authorized rows already returned by the individual work APIs. */
export function usePersonalListFilters<T extends ProjectEntry>(entries:Ref<T[]|null>, title:(entry:T)=>string, identifier?:(entry:T)=>string|undefined) {
  const project=ref(''), keyword=ref('')
  const key=(entry:T):string=>JSON.stringify([entry.project.tenant,entry.project.project])
  const projects=computed(()=>{
    const choices=new Map<string,Project>()
    for(const entry of entries.value ?? [])choices.set(key(entry),entry.project)
    const names=new Map<string,number>()
    for(const item of choices.values())names.set(item.name,(names.get(item.name) ?? 0)+1)
    return [...choices.entries()].map(([id,item])=>({id,label:(names.get(item.name) ?? 0)>1?`${item.name} · ${item.tenant}/${item.project}`:item.name})).sort((a,b)=>a.label.localeCompare(b.label,'zh-CN'))
  })
  const filtered=computed(()=>{const term=keyword.value.trim().toLocaleLowerCase();return (entries.value ?? []).filter(entry=>(!project.value || key(entry)===project.value) && matchesPersonalKeyword(title(entry),term,identifier?.(entry)))})
  const labels=computed(()=>new Map(projects.value.map(choice=>[choice.id,choice.label])))
  function projectLabel(entry:T):string { return labels.value.get(key(entry)) ?? entry.project.name }
  function clear():void { project.value='';keyword.value='' }
  return { project, keyword, projects, filtered, clear, projectLabel }
}
