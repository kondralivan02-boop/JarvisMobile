#!/usr/bin/env python3
"""Fail-closed Lab release gate. Structural APK checks are not Android runtime tests."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
REFERENCE = Path(__file__).with_name('lab_release_reference.json')

class ReleaseBlocked(RuntimeError): pass

def require(condition, reason):
    if not condition: raise ReleaseBlocked(reason)

def run(command, reason):
    try:
        p = subprocess.run([str(x) for x in command], cwd=ROOT, capture_output=True, text=True, timeout=120)
    except (OSError, subprocess.TimeoutExpired):
        raise ReleaseBlocked(reason) from None
    require(p.returncode == 0, reason)
    return p.stdout

def tools():
    sdk = Path(os.environ.get('ANDROID_SDK_ROOT') or os.environ.get('ANDROID_HOME') or '/missing-sdk')
    def pick(pattern):
        paths = sorted(sdk.glob(pattern), key=lambda p: tuple(map(int, re.findall(r'\d+', str(p)))))
        require(bool(paths), 'Android SDK tool missing: ' + pattern.split('/')[-1])
        return paths[-1]
    return dict(signer=pick('build-tools/*/apksigner'), analyzer=pick('cmdline-tools/*/bin/apkanalyzer'), align=pick('build-tools/*/zipalign'))

def check_hash(path, expected):
    require(re.fullmatch(r'[0-9a-f]{64}', expected or '') is not None, 'Expected APK SHA-256 is required')
    digest = hashlib.sha256()
    try:
        with Path(path).open('rb') as stream:
            for chunk in iter(lambda: stream.read(1024*1024), b''): digest.update(chunk)
    except OSError: raise ReleaseBlocked('APK file unavailable') from None
    require(digest.hexdigest() == expected, 'APK SHA-256 mismatch')
    return digest.hexdigest()

def inspect_identity(path, sdk):
    verified = run([sdk['signer'], 'verify', '--verbose', '--print-certs', path], 'APK signature invalid or absent')
    matches = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$', verified, re.M)
    require(len(matches) == 1, 'Exactly one APK signer is required')
    require('Verified using v2 scheme (APK Signature Scheme v2): true' in verified, 'APK v2 signature required')
    def field(name): return run([sdk['analyzer'], 'manifest', name, path], 'APK manifest inspection failed').strip()
    version = field('version-code')
    require(version.isdigit(), 'Invalid versionCode')
    return dict(package=field('application-id'), version=int(version), certificate=matches[0])

def validate_update(previous, candidate, certificate):
    require(previous['certificate'] == candidate['certificate'] == certificate, 'Signer differs from authorized previous release certificate')
    require(previous['package'] == candidate['package'] == 'io.jarvis.mobile.lab', 'applicationId must be io.jarvis.mobile.lab')
    require(candidate['version'] >= previous['version'], 'versionCode downgrade refused')

def validate_config(code, expected_ref):
    def string(name):
        match = re.search(r'(?m)^\.field[^\n]*\b'+name+r':Ljava/lang/String;\s*=\s*"([^"\n]*)"', code)
        require(match is not None, 'BuildConfig field missing: ' + name)
        return match.group(1)
    require(string('APPLICATION_ID') == 'io.jarvis.mobile.lab', 'BuildConfig applicationId is not Lab')
    require(string('OWNER_DEVICE_SHA256') == '' and string('OWNER_ACCOUNT_SHA256') == '', 'Lab owner-binding fields must be empty')
    require(re.fullmatch(r'[0-9a-f]{40}', expected_ref or '') is not None, 'Exact build commit is required')
    require(string('BUILD_REF') == expected_ref, 'BUILD_REF mismatch or dirty build')

def validate_authority(owner, authority, engine):
    require('->LOCAL_APP:' in owner, 'Compiled OwnerGate LOCAL_APP mode missing')
    constructor = re.search(r'\.method public constructor <init>\(.*?\.end method', owner, re.S)
    require(constructor is not None, 'OwnerGate constructor missing')
    body = constructor.group()
    identity = re.search(r'new-instance[^\n]*DeviceIdentity;', body)
    if identity:
        prefix = body[:identity.start()]
        require('->localApp:Z' in prefix and re.search(r'\bif-(?:eqz|nez)\b', prefix), 'Lab DeviceIdentity constructor is unconditional')
    for marker in ['ConfirmationTicketGate;->takeForDispatch(', 'AgentCommandCancellation;->isActive(', 'KeyguardManager;->isDeviceLocked(', 'KeyguardManager;->isKeyguardLocked(', 'Context;->checkSelfPermission(', 'local-app-v1:']:
        require(marker in authority, 'Compiled operation authority guard missing')
    require('AndroidOperationAuthority;->requireNativeDispatch(' in engine, 'Compiled ActionEngine dispatch guard missing')

def scan_archive(path):
    # Known-format detection, not a promise to identify arbitrary embedded secrets.
    pem = re.compile(rb'-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----(?:\r?\n|\\n)(?:[A-Za-z0-9+/=]{40,}(?:\r?\n|\\n)){2}')
    token_body = rb'(?:sk-(?:proj-)?[A-Za-z0-9_-]{24,}|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,})'
    token = re.compile(token_body)
    text_token = re.compile(rb'(?<![A-Za-z0-9_-])' + token_body)
    try:
        with zipfile.ZipFile(path) as archive:
            entries = archive.infolist()
            require(len(entries) <= 20000 and sum(x.file_size for x in entries) <= 512*1024*1024, 'APK archive bounds exceeded')
            require(len({x.filename for x in entries}) == len(entries), 'Duplicate APK ZIP entries')
            for entry in entries:
                name = Path(entry.filename).name.lower()
                require(not (name.endswith(('.jks', '.p12', '.pfx', '.keystore', '.key')) or name.startswith('.env')), 'Key container or environment file inside APK')
                require(entry.file_size <= 256*1024*1024, 'APK entry bounds exceeded')
                # Vosk model names contain the letters "sk-" inside a word.
                # Only plain-text formats use a lexical boundary; DEX/native
                # strings may follow an ASCII length byte, so remain unbounded.
                token_pattern = text_token if Path(name).suffix in {'.txt','.md','.json','.properties'} else token
                tail = b''
                with archive.open(entry) as stream:
                    while chunk := stream.read(1024*1024):
                        data = tail + chunk
                        require(not pem.search(data) and not token_pattern.search(data), 'Known private key or token material inside APK')
                        tail = data[-2048:]
    except (OSError, zipfile.BadZipFile, RuntimeError) as error:
        if isinstance(error, ReleaseBlocked): raise
        raise ReleaseBlocked('APK ZIP integrity invalid') from None

def verify_release(previous, candidate, expected_hash, expected_ref, update_only=False):
    sdk = tools()
    reference = json.loads(REFERENCE.read_text())
    old = inspect_identity(previous, sdk)
    new = inspect_identity(candidate, sdk)
    validate_update(old, new, reference['certificateSha256'])
    require(old['version'] >= reference['minimumPreviousVersionCode'], 'Previous versionCode predates the release reference')
    if update_only: return dict(status='UPDATE COMPATIBILITY PASS', **new)
    check_hash(candidate, expected_hash)
    validate_config(run([sdk['analyzer'], 'dex', 'code', '--class', 'io.jarvis.mobile.BuildConfig', candidate], 'BuildConfig DEX unavailable'), expected_ref)
    dex = lambda name: run([sdk['analyzer'], 'dex', 'code', '--class', 'io.jarvis.mobile.'+name, candidate], 'Required safety DEX unavailable')
    validate_authority(dex('security.OwnerGate'), dex('agent.AndroidOperationAuthority'), dex('agent.ActionEngine'))
    require(run(['git','rev-parse','HEAD'], 'Build source unavailable').strip() == expected_ref, 'Release source HEAD differs from expected commit')
    require(not run(['git','status','--porcelain'], 'Build source status unavailable').strip(), 'Release source tree is dirty')
    for validator in ['validate_lab_local_authority.py','validate_operation_authority.py']:
        run([sys.executable, ROOT/'scripts'/validator], 'Source authority contract failed')
    scan_archive(candidate)
    run([sdk['align'], '-c', '-P', '16', '4', candidate], 'APK alignment invalid')
    check_hash(candidate, expected_hash)
    return dict(status='RELEASE PASS', **new, buildRef=expected_ref, sha256=expected_hash, bytes=Path(candidate).stat().st_size, labMode='LOCAL_APP', ownerBindings='EMPTY', secretScan='known formats only', deviceTest='NOT RUN')

class Parser(argparse.ArgumentParser):
    def error(self, message): raise ReleaseBlocked('Required release arguments missing or invalid')

def main():
    parser = Parser()
    parser.add_argument('--previous', required=True, type=Path)
    parser.add_argument('--apk', required=True, type=Path)
    parser.add_argument('--expected-sha256')
    parser.add_argument('--expected-build-ref')
    parser.add_argument('--update-only', action='store_true')
    args = parser.parse_args()
    print(json.dumps(verify_release(args.previous.resolve(), args.apk.resolve(), args.expected_sha256, args.expected_build_ref, args.update_only), indent=2))

if __name__ == '__main__':
    try: main()
    except (ReleaseBlocked, OSError, ValueError, KeyError):
        # Never include APK strings, environment values or tool stderr in errors.
        error = sys.exc_info()[1]
        print('RELEASE BLOCKED: ' + (str(error) if isinstance(error, ReleaseBlocked) else 'Invalid release input'), file=sys.stderr)
        sys.exit(3)
