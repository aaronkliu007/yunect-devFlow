/** Parse a three-column CSV or a DevFlow export without silently accepting malformed quoting. */
export function parseTestCaseCsv(input:string):string[][] {
 const source=input.replace(/^\uFEFF/,'');if(source.includes('\uFFFD'))throw new Error('invalid encoding')
 const rows:string[][]=[];let row:string[]=[],field='',quoted=false,closed=false
 const endField=()=>{row.push(field.trim());field='';closed=false}
 const endRow=()=>{endField();if(row.some(value=>value.length))rows.push(row);row=[]}
 for(let i=0;i<source.length;i++){
  const char=source[i]!
  if(quoted){if(char==='"'){if(source[i+1]==='"'){field+='"';i++}else{quoted=false;closed=true}}else field+=char;continue}
  if(char==='"'){if(field || closed)throw new Error('invalid quote');quoted=true}
  else if(char===',')endField()
  else if(char==='\n' || char==='\r'){if(char==='\r' && source[i+1]==='\n')i++;endRow()}
  else {if(closed)throw new Error('unexpected text after quote');field+=char}
 }
 if(quoted)throw new Error('unclosed quote');if(field || row.length || closed)endRow()
 if(rows[0]?.join(',')==='编号,标题,版本,测试步骤,预期结果,关联需求编号,需求版本'){
  rows.shift();if(rows.some(parts=>parts.length!==7))throw new Error('invalid exported row')
  for(let i=0;i<rows.length;i++){const part=rows[i]!;rows[i]=[part[1]!,part[3]!,part[4]!]}
 }else if(rows[0]?.join(',')==='标题,测试步骤,预期结果')rows.shift()
 if(!rows.length || rows.length>100 || rows.some(parts=>parts.length!==3 || parts.some(part=>!part) || parts[0]!.length>255))throw new Error('invalid rows')
 return rows
}
