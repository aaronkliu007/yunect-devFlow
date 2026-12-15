const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

/** Only configured origins and non-sensitive object identifiers cross the browser boundary. */
function build(origin: string, project: string, id: string, path:'discussion'|'draft-completion'): string {
  const url = new URL(origin)
  const local = ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
  if ((url.protocol !== 'https:' && !(url.protocol === 'http:' && local)) || url.username || url.password ||
      url.pathname !== '/' || url.search || url.hash || !project || project !== project.trim() || project.length > 128 ||
      project === '.' || project === '..' || /[\\/%\u0000-\u001f\u007f]/.test(project) || !uuid.test(id)) throw new Error('Invalid discussion link')
  url.hash = `/${path}?${new URLSearchParams({ project, id })}`
  return url.toString()
}
export function discussionLink(origin: string, project: string, id: string): string {return build(origin,project,id,'discussion')}
export function draftCompletionLink(origin: string, project: string, id: string): string {return build(origin,project,id,'draft-completion')}
