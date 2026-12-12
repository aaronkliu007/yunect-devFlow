export type NamedProjectMember = {issuer:string;subject:string;displayName?:string|null}

/** Disambiguate only the members currently returned by the authorized project search. */
export function memberLabel(member:NamedProjectMember, choices:readonly NamedProjectMember[] | null):string {
 const name=member.displayName || member.subject
 const duplicates=(choices ?? []).filter(candidate=>(candidate.displayName || candidate.subject)===name)
 if(duplicates.length<2)return name
 const subjectDuplicate=duplicates.filter(candidate=>candidate.subject===member.subject).length>1
 return `${name} · ${member.subject}${subjectDuplicate ? ` · ${member.issuer}` : ''}`
}
