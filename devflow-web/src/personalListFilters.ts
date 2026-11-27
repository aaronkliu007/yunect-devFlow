import { computed, ref, type Ref } from 'vue'

type Project = { tenant:string; project:string; name:string }
type ProjectEntry = { project:Project }

/** Match the displayed identifier as typed, or with a short typed number zero-padded. */
export function matchesPersonalKeyword(text:string, keyword:string):boolean {
  const value=text.toLocaleLowerCase(), term=keyword.trim().toLocaleLowerCase()
  if(!term || value.includes(term))return true
  const short=/^(req|task|bug|case|design)-(\d{1,4})$/i.exec(term)
  return !!short && value.includes(`${short[1]}-${short[2]!.padStart(5,'0')}`)
}

/** Filters only the authorized rows already returned by the individual work APIs. */
export function usePersonalListFilters<T extends ProjectEntry>(entries:Ref<T[]|null>, title:(entry:T)=>string) {
  const project=ref(''), keyword=ref('')
  const key=(entry:T):string=>JSON.stringify([entry.project.tenant,entry.project.project])
  const projects=computed(()=>{
    const choices=new Map<string,Project>()
    for(const entry of entries.value ?? [])choices.set(key(entry),entry.project)
    const names=new Map<string,number>()
    for(const item of choices.values())names.set(item.name,(names.get(item.name) ?? 0)+1)
    return [...choices.entries()].map(([id,item])=>({id,label:(names.get(item.name) ?? 0)>1?`${item.name} · ${item.tenant}/${item.project}`:item.name})).sort((a,b)=>a.label.localeCompare(b.label,'zh-CN'))
  })
  const filtered=computed(()=>{const term=keyword.value.trim().toLocaleLowerCase();return (entries.value ?? []).filter(entry=>(!project.value || key(entry)===project.value) && matchesPersonalKeyword(title(entry),term))})
  const labels=computed(()=>new Map(projects.value.map(choice=>[choice.id,choice.label])))
  function projectLabel(entry:T):string { return labels.value.get(key(entry)) ?? entry.project.name }
  function clear():void { project.value='';keyword.value='' }
  return { project, keyword, projects, filtered, clear, projectLabel }
}
