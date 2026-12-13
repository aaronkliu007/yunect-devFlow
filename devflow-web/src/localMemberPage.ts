export type LocalMember = {issuer:string;subject:string;displayName?:string|null}

/** Merge a bounded local-member page without losing the initial external-identity results. */
export function mergeLocalMemberPage<T extends LocalMember>(previous:T[], page:{members:T[];nextCursor:string|null}, cursor:string|null):{members:T[];nextCursor:string|null} {
 if(!Array.isArray(page?.members) || page.members.some(m=>typeof m?.issuer!=='string' || !m.issuer || typeof m?.subject!=='string' || !m.subject) || (page.nextCursor!==null && (typeof page.nextCursor!=='string' || !page.nextCursor || page.nextCursor===cursor)))throw new Error('成员分页暂不可用。')
 const members=new Map(previous.map(m=>[JSON.stringify([m.issuer,m.subject]),m]));page.members.forEach(m=>members.set(JSON.stringify([m.issuer,m.subject]),m))
 return {members:[...members.values()],nextCursor:page.nextCursor}
}
