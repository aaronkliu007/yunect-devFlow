type MemberIdentity = { issuer:string; subject:string; displayName?:string|null }

/** Keep names readable while making same-named choices distinguishable. */
export function memberLabel(member:MemberIdentity, choices:readonly MemberIdentity[]|null):string {
 const name=member.displayName?.trim() || member.subject
 const duplicates=choices?.filter(choice=>(choice.displayName?.trim() || choice.subject)===name).length ?? 0
 return duplicates>1 ? `${name}（${member.subject} · ${member.issuer}）` : name
}
