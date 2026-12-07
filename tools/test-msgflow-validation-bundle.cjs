const {test}=require('node:test');
const assert=require('node:assert/strict');
const {spawnSync}=require('node:child_process');
const fs=require('node:fs');
const os=require('node:os');
const path=require('node:path');
const {createHash,randomUUID}=require('node:crypto');

test('builds a validated independent DevFlow handoff bundle',()=>{
 const root=path.resolve(__dirname,'..'),msgflow=path.resolve(root,'..','yunect-msgFlow');
 const address=Object.values(os.networkInterfaces()).flat().find(x=>x&&x.family==='IPv4'&&!x.internal)?.address;
 assert.ok(address,'a local non-loopback IPv4 address is required');
 const out=path.join(root,'build','reports','msgflow-validation-bundle-'+randomUUID());
 const args=['-NoProfile','-File',path.join(root,'tools','build-msgflow-validation-bundle.ps1'),'-MsgFlowRepository',msgflow,'-BindAddress',address,'-OutputDirectory',out];
 const result=spawnSync('pwsh',args,{cwd:root,encoding:'utf8',timeout:600000,maxBuffer:8*1024*1024});
 assert.equal(result.status,0,`${result.stdout}\n${result.stderr}`);
 const manifest=JSON.parse(fs.readFileSync(path.join(out,'manifest.json'),'utf8'));
 assert.equal(manifest.crossProductBrowserTest,'passed');assert.equal(manifest.devflowDatabaseMode,'shared-test-only');
 const names=manifest.files.map(x=>x.path);
 for(const required of ['README.md','devflow-app.jar','schema-preview.json','web/index.html','deploy/nginx.conf','deploy/Dockerfile','docs/integrations/devflow-open-api.md'])assert.ok(names.includes(required),required);
 assert.ok(names.some(x=>/^web\/assets\/.*\.js$/.test(x)));assert.ok(names.every(x=>!/(?:\.env|settings\.xml|ready\.json|secret|keystore)/i.test(x)));
 for(const entry of manifest.files){const content=fs.readFileSync(path.join(out,...entry.path.split('/')));assert.equal(entry.sha256,createHash('sha256').update(content).digest('hex'));}
 const plan=JSON.parse(fs.readFileSync(path.join(out,'schema-preview.json'),'utf8'));assert.equal(plan.executed,false);assert.equal(plan.mode,'shared-test-only');
 assert.deepEqual(plan.modules.map(x=>x.module),['tenant','project','work-item','local-auth']);
 for(const module of plan.modules){assert.ok(module.files.length>0);let previous=0;for(const file of module.files){assert.ok(file.version>previous);previous=file.version;assert.match(file.sql,/\S/);assert.equal(file.sha256,createHash('sha256').update(file.sql,'utf8').digest('hex'))}}
 const second=spawnSync('pwsh',args,{cwd:root,encoding:'utf8',timeout:30000});assert.notEqual(second.status,0);
});
