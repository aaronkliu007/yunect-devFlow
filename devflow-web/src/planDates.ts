export function validDueDate(value:string|null|undefined):value is string {
 if(!value)return false
 const match=/^(\d{4})-(\d{2})-(\d{2})$/.exec(value);if(!match)return false
 const year=Number(match[1]),month=Number(match[2]),day=Number(match[3]);if(year<1000)return false;const date=new Date(Date.UTC(year,month-1,day))
 return date.getUTCFullYear()===year && date.getUTCMonth()===month-1 && date.getUTCDate()===day
}
export function localDate(now:number):string {
 const date=new Date(now)
 return `${date.getFullYear()}-${String(date.getMonth()+1).padStart(2,'0')}-${String(date.getDate()).padStart(2,'0')}`
}
export function beijingDate(now:number):string {
 const parts=new Intl.DateTimeFormat('en-US',{timeZone:'Asia/Shanghai',year:'numeric',month:'2-digit',day:'2-digit'}).formatToParts(new Date(now))
 const part=(type:string)=>parts.find(value=>value.type===type)?.value ?? ''
 return `${part('year')}-${part('month')}-${part('day')}`
}
export function addCalendarDays(date:string,days:number):string {
 const result=new Date(`${date}T00:00:00Z`);result.setUTCDate(result.getUTCDate()+days)
 return result.toISOString().slice(0,10)
}
export function beijingWeek(now:number,previous=false):[string,string] {
 const today=beijingDate(now), weekday=new Date(`${today}T00:00:00Z`).getUTCDay()
 const start=addCalendarDays(today,-((weekday+6)%7)-(previous?7:0))
 return [start,addCalendarDays(start,6)]
}
