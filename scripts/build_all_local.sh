#!/usr/bin/env bash
# Local-only isolated matrix; never installs APKs, dispatches CI or prints bindings.
set -uo pipefail
ROOT="$(git rev-parse --show-toplevel)"
OUT="${JARVIS_ALL_OUTPUT:-$ROOT/artifacts/all-local}"
mkdir -p "$OUT"
python3 - "$ROOT" "$OUT" <<'PY'
import os,sys,pathlib,subprocess,json,tempfile,hashlib,re
root,out=map(pathlib.Path,sys.argv[1:]); results=[]
refs={'pr16':'fix/camera-dispatch-last-check-20261011','pr17':'feature/action-trust-policy-v2-20261011','runtime':'feature/runtime-self-test','performance':'feature/runtime-performance-sampling-20261009'}
work=pathlib.Path(tempfile.mkdtemp(prefix='jarvis-matrix-',dir='/workspace'))
def run(args,cwd,log,env=None):
 with log.open('ab') as f:return subprocess.run(args,cwd=cwd,env=env,stdout=f,stderr=subprocess.STDOUT).returncode
copies={}
for name,branch in refs.items():
 log=out/(name+'-setup.log')
 if run(['git','fetch','origin','refs/heads/'+branch],root,log):continue
 sha=subprocess.check_output(['git','rev-parse','FETCH_HEAD'],cwd=root,text=True).strip()
 path=work/name
 if name=='performance':
  code=run(['git','clone','--shared','--no-checkout',str(root),str(path)],root,log)
  if code==0:code=run(['git','switch','-c',branch,sha],path,log)
 else:code=run(['git','worktree','add','--detach',str(path),sha],root,log)
 if code==0:copies[name]=path
if 'pr16' in copies and 'pr17' in copies:
 p=work/'combined';run(['git','worktree','add','--detach',str(p),'HEAD'],copies['pr16'],out/'combined-setup.log')
 base=subprocess.check_output(['git','merge-base',str(subprocess.check_output(['git','rev-parse','HEAD'],cwd=copies['pr16'],text=True).strip()),str(subprocess.check_output(['git','rev-parse','HEAD'],cwd=copies['pr17'],text=True).strip())],cwd=root,text=True).strip()
 patch=subprocess.check_output(['git','diff','--binary',base,'HEAD'],cwd=copies['pr17'])
 r=subprocess.run(['git','apply','--3way'],cwd=p,input=patch,capture_output=True)
 (out/'combined-setup.log').write_bytes(r.stdout+r.stderr)
 if r.returncode==0:copies['combined']=p
 else:results.append({'variant':'combined','status':'FAIL','reason':'patch conflict'})
def binding(prefix):return all(len(os.getenv(prefix+x,''))==64 and all(c in '0123456789abcdefABCDEF' for c in os.getenv(prefix+x,'')) for x in ['DEVICE_SHA256','ACCOUNT_SHA256'])
def job(name,key,script,apk,package,owner=None):
 log=out/(name+'.log');entry={'variant':name};results.append(entry)
 if key not in copies:entry.update(status='BLOCKED',reason='checkout unavailable');return
 p=copies[key];entry['source_diff_sha256']=hashlib.sha256(subprocess.check_output(['git','diff','HEAD','--binary'],cwd=p)).hexdigest();entry['head']=subprocess.check_output(['git','rev-parse','HEAD'],cwd=p,text=True).strip()
 if owner and not binding(owner):entry.update(status='BLOCKED',reason='required protected owner-binding variables absent or invalid');return
 if not (p/script).exists():entry.update(status='SKIP',reason='entrypoint absent');return
 env=dict(os.environ);env['JARVIS_LAB_ARTIFACT_DIR']=str(out/name)
 if run(['bash',script],p,log,env):entry.update(status='FAIL',reason='see '+str(log));return
 a=p/apk
 if not a.exists():entry.update(status='FAIL',reason='APK absent');return
 sdk=pathlib.Path(os.getenv('ANDROID_HOME',''));signers=sorted(sdk.glob('build-tools/*/apksigner'));analyzers=list(sdk.glob('cmdline-tools/**/apkanalyzer'))
 if not signers or not analyzers:entry.update(status='BLOCKED',reason='verification tools missing');return
 if run([str(signers[-1]),'verify','--verbose','--print-certs',str(a)],p,log):entry.update(status='FAIL',reason='signature');return
 actual=subprocess.check_output([str(analyzers[0]),'manifest','application-id',str(a)],text=True).strip()
 if actual!=package:entry.update(status='FAIL',reason='package mismatch');return
 previous=os.getenv('JARVIS_PREVIOUS_'+name.upper()+'_APK') or (os.getenv('JARVIS_LAB_PREVIOUS_APK') if package.endswith('.lab') else None)
 if previous:
  try:
   old_id=subprocess.check_output([str(analyzers[0]),'manifest','application-id',previous],text=True).strip()
   def cert(file):
    text=subprocess.check_output([str(signers[-1]),'verify','--print-certs',str(file)],text=True)
    return re.search(r'Signer #1 certificate SHA-256 digest: (\S+)',text).group(1)
   if old_id!=actual or cert(previous)!=cert(a):entry.update(status='BLOCKED',reason='update package/certificate mismatch');return
  except (subprocess.CalledProcessError,AttributeError,OSError):entry.update(status='BLOCKED',reason='previous APK verification failed');return
 dest=out/(name+'.apk');dest.write_bytes(a.read_bytes())
 entry.update(status='PASS',package=actual,size=dest.stat().st_size,sha256=hashlib.sha256(dest.read_bytes()).hexdigest(),apk=str(dest),update_check='PASS' if previous else 'NOT_RUN: previous APK not supplied',mode='owner-bound' if owner or binding('JARVIS_LAB_OWNER_') else 'enrollment-only' if package.endswith('.lab') else 'bootstrap')
job('bootstrap','pr16','scripts/build_bootstrap_local.sh','bootstrap/build/outputs/apk/debug/bootstrap-debug.apk','io.jarvis.mobile.bootstrap')
job('runtime','runtime','scripts/build_runtime_self_test.sh','app/build/outputs/apk/debug/app-debug.apk','io.jarvis.mobile','JARVIS_OWNER_')
job('lab','runtime','scripts/build_lab.sh','app/build/outputs/apk/lab/app-lab.apk','io.jarvis.mobile.lab')
job('performance','performance','scripts/build_performance_lab.sh','app/build/outputs/apk/lab/app-lab.apk','io.jarvis.mobile.lab','JARVIS_LAB_OWNER_')
for key,test in [('pr16','scripts/test_camera_observed_tap_gate.sh'),('pr17','scripts/test_action_trust_v2.sh'),('combined','scripts/test_action_trust_v2.sh')]:
 if key in copies:
  code=run(['bash',test],copies[key],out/(key+'-profile.log'))
  results.append({'variant':key+'-profile','status':'PASS' if not code else 'FAIL'})
 job(key,key,'scripts/build_lab.sh','app/build/outputs/apk/lab/app-lab.apk','io.jarvis.mobile.lab')
if 'combined' in copies:
 env=dict(os.environ);env['JARVIS_STRESS_SOURCE']=str(copies['combined'])
 if (root/'scripts/test_local_stress.sh').exists():
  code=run(['bash',str(root/'scripts/test_local_stress.sh')],root,out/'stress.log',env)
  results.append({'variant':'stress-10000','status':'PASS' if code==0 else 'FAIL','android_device':'NOT_RUN'})
if 'combined' in copies:
 failures=[]
 for validator in sorted((copies['combined']/'scripts').glob('validate_*.py')):
  if run(['python3',str(validator)],copies['combined'],out/'combined-all-validators.log'):failures.append(validator.name)
 results.append({'variant':'combined-all-validators','status':'FAIL' if failures else 'PASS','count':len(list((copies['combined']/'scripts').glob('validate_*.py'))),'failures':failures})
(out/'summary.json').write_text(json.dumps(results,indent=2)+'\n');print(json.dumps(results,indent=2));print('ISOLATED COPIES:',work)
raise SystemExit(1 if any(r['status'] in ('FAIL','BLOCKED') for r in results) else 0)
PY
