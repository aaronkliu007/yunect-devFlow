import importlib.util
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest import mock

ROOT=Path(__file__).resolve().parents[2]
spec=importlib.util.spec_from_file_location('bundle',ROOT/'tools/build_standalone_validation_bundle.py')
bundle=importlib.util.module_from_spec(spec);spec.loader.exec_module(bundle)

class PortableBundleTest(unittest.TestCase):
 @unittest.skipIf(os.name=='nt','POSIX executable integration')
 def test_posix_command_line_with_tools_and_paths_containing_spaces(self):
  with tempfile.TemporaryDirectory(prefix='devflow bundle ') as directory:
   root=Path(directory)/'source repo';root.mkdir();tools=root/'tools';tools.mkdir();fake=Path(directory)/'fake bin';fake.mkdir()
   def write(path,text):
    path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text,encoding='utf8')
   script=tools/'build_standalone_validation_bundle.py';script.write_bytes((ROOT/'tools/build_standalone_validation_bundle.py').read_bytes())
   for name,body in {'git':'if [ "$1" = rev-parse ]; then echo abcd; fi','mvn':'exit 0','pnpm':'test "$VITE_LOCAL_AUTH" = true && test -z "$VITE_MSGFLOW_ORIGIN"'}.items():
    executable=fake/name;write(executable,'#!/bin/sh\n'+body+'\n');executable.chmod(0o755)
   write(root/'devflow-app/target/devflow-app-1.0.0-SNAPSHOT.jar','jar');write(root/'devflow-web/dist/index.html','web')
   write(root/'devflow-web/deploy/Dockerfile','COPY dist/ /usr/share/nginx/html/');write(root/'devflow-app/deploy/Dockerfile','ARG APP_JAR=target/devflow-app-1.0.0-SNAPSHOT.jar');write(root/'devflow-web/deploy/nginx.conf','nginx')
   for name in bundle.RECOVERY:write(root/'deploy'/name,name)
   write(root/'deploy/README.validation-bundle.md','validation');write(root/'docs/architecture/2026-12-04-tenant-module-migration.md','migration');(tools/'verify-validation-bundle.py').write_bytes((ROOT/'tools/verify-validation-bundle.py').read_bytes())
   target=Path(directory)/'output bundle';environment=os.environ.copy();environment['PATH']=str(fake)+os.pathsep+environment['PATH'];environment['VITE_MSGFLOW_ORIGIN']='https://not-used.example'
   result=subprocess.run([os.sys.executable,str(script),str(target)],env=environment,capture_output=True,text=True)
   self.assertEqual(0,result.returncode,result.stderr);self.assertEqual('abcd',json.loads((target/'manifest.json').read_text(encoding='utf8'))['gitHead']);self.assertTrue((target/'web/index.html').is_file())
   verified=subprocess.run([os.sys.executable,str(target/'verify-validation-bundle.py')],capture_output=True,text=True);self.assertEqual(0,verified.returncode,verified.stderr)

 def test_nonempty_output_and_dist_descendant_are_rejected_without_building(self):
  with tempfile.TemporaryDirectory() as directory:
   root=Path(directory);target=root/'output';target.mkdir();marker=target/'keep';marker.write_text('keep')
   with mock.patch.object(bundle,'tool') as tool:
    with self.assertRaises(ValueError):bundle.build(target,root)
    with self.assertRaises(ValueError):bundle.build(root/'devflow-web/dist/nested',root)
    tool.assert_not_called()
   self.assertEqual('keep',marker.read_text())

 def test_bundle_contains_hashed_artifacts_and_isolates_frontend_configuration(self):
  with tempfile.TemporaryDirectory() as directory:
   root=Path(directory)/'repo';root.mkdir();output=Path(directory)/'output'
   def write(path,text):
    p=root/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8')
   write('devflow-app/target/devflow-app-1.0.0-SNAPSHOT.jar','jar');write('devflow-web/dist/index.html','web')
   write('devflow-web/deploy/Dockerfile','COPY dist/ /usr/share/nginx/html/');write('devflow-app/deploy/Dockerfile','ARG APP_JAR=target/devflow-app-1.0.0-SNAPSHOT.jar');write('devflow-web/deploy/nginx.conf','nginx')
   for name in bundle.RECOVERY:write('deploy/'+name,name)
   write('deploy/README.validation-bundle.md','validation');write('docs/architecture/2026-12-04-tenant-module-migration.md','migration');write('tools/verify-validation-bundle.py','verify')
   def run(args,**kwargs):
    result=mock.Mock();value='abcdef\n' if 'rev-parse' in args else '';result.stdout=value if kwargs.get('text') else value.encode()
    if 'build' in args:self.assertEqual('true',kwargs['env']['VITE_LOCAL_AUTH']);self.assertEqual('',kwargs['env']['VITE_MSGFLOW_ORIGIN'])
    return result
   with mock.patch.object(bundle,'tool',side_effect=lambda x:x),mock.patch.object(bundle.subprocess,'run',side_effect=run):bundle.build(output,root)
   data=json.loads((output/'manifest.json').read_text(encoding='utf8'));self.assertEqual('not-run',data['backendTests']);self.assertFalse(data['dirty'])
   for entry in data['files']:self.assertEqual(bundle.digest(output/entry['path']),entry['sha256'])
   self.assertIn('COPY web/',(output/'deploy/frontend.Dockerfile').read_text(encoding='utf8'))
   self.assertIn('ARG APP_JAR=devflow-app.jar',(output/'deploy/backend.Dockerfile').read_text(encoding='utf8'))
   changed=Path(directory)/'changed-output'
   with mock.patch.object(bundle,'tool',side_effect=lambda x:x),mock.patch.object(bundle.subprocess,'run',side_effect=run),mock.patch.object(bundle,'source_snapshot',side_effect=['before','before','after']):
    with self.assertRaisesRegex(RuntimeError,'复制期间'):bundle.build(changed,root)
   self.assertTrue((changed/'devflow-app.jar').is_file());self.assertFalse((changed/'manifest.json').exists())

 def test_snapshot_detects_changes_to_tracked_untracked_and_index(self):
  with tempfile.TemporaryDirectory() as directory:
   root=Path(directory)/'repo';root.mkdir();output=root/'out'
   def git(*args):return subprocess.run(['git',*args],cwd=root,check=True,capture_output=True)
   git('init','-q');git('config','user.email','test@example.invalid');git('config','user.name','Test')
   (root/'tracked.txt').write_text('one',encoding='utf8');git('add','tracked.txt');git('commit','-qm','initial')
   (root/'untracked.txt').write_text('one',encoding='utf8');original=bundle.source_snapshot('git',root,output)
   (root/'untracked.txt').write_text('two',encoding='utf8');self.assertNotEqual(original,bundle.source_snapshot('git',root,output))
   (root/'untracked.txt').write_text('one',encoding='utf8');(root/'tracked.txt').write_text('two',encoding='utf8');self.assertNotEqual(original,bundle.source_snapshot('git',root,output))
   git('add','tracked.txt');staged=bundle.source_snapshot('git',root,output);git('reset','-q');self.assertNotEqual(staged,bundle.source_snapshot('git',root,output))
   before=bundle.source_snapshot('git',root,output);output.mkdir();(output/'bundle.txt').write_text('output',encoding='utf8');self.assertEqual(before,bundle.source_snapshot('git',root,output))

 def test_build_rejects_changed_source_before_creating_manifest(self):
  with tempfile.TemporaryDirectory() as directory:
   root=Path(directory)/'repo';root.mkdir();output=Path(directory)/'output'
   def write(path,text):
    p=root/path;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text,encoding='utf8')
   write('devflow-app/target/devflow-app-1.0.0-SNAPSHOT.jar','jar');write('devflow-web/dist/index.html','web')
   write('devflow-web/deploy/Dockerfile','COPY dist/ /usr/share/nginx/html/');write('devflow-app/deploy/Dockerfile','ARG APP_JAR=target/devflow-app-1.0.0-SNAPSHOT.jar')
   def run(args,**kwargs):
    result=mock.Mock();result.stdout='abcdef\n' if kwargs.get('text') and 'rev-parse' in args else ('' if kwargs.get('text') else b'');return result
   with mock.patch.object(bundle,'tool',side_effect=lambda x:x),mock.patch.object(bundle.subprocess,'run',side_effect=run),mock.patch.object(bundle,'source_snapshot',side_effect=['before','after']):
    with self.assertRaisesRegex(RuntimeError,'构建期间'):bundle.build(output,root)
   self.assertFalse((output/'manifest.json').exists())

if __name__=='__main__':unittest.main()
