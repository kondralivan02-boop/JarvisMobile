#!/usr/bin/env python3
"""Sign with an existing authorized key; publish no output until the release gate passes."""
import hashlib
import json
import os
from pathlib import Path
import sys
import tempfile

from verify_lab_release import REFERENCE, Parser, ReleaseBlocked, check_hash, inspect_identity, require, run, tools, verify_release

def sign(candidate, previous, output, input_hash, build_ref):
    candidate, previous, output = candidate.resolve(), previous.resolve(), output.resolve()
    require(not output.exists(), 'Refusing to overwrite an APK')
    check_hash(candidate, input_hash)
    reference = json.loads(REFERENCE.read_text())
    sdk = tools()
    old = inspect_identity(previous, sdk)
    require(old['certificate'] == reference['certificateSha256'], 'Previous APK does not match release signing identity')
    def setting(name):
        value = os.environ.get(name, '').strip()
        require(bool(value), 'Protected signing selector missing: ' + name)
        return value
    keystore = Path(setting('JARVIS_LAB_KEYSTORE'))
    alias = setting('JARVIS_LAB_KEY_ALIAS')
    password = Path(setting('JARVIS_LAB_KEYSTORE_PASSWORD_FILE'))
    require(keystore.is_file() and password.is_file(), 'Protected signing files unavailable')
    keytool = Path(os.environ.get('JAVA_HOME', '/missing-java'))/'bin/keytool'
    # Only a public certificate leaves keytool. Passwords stay in the protected file.
    import subprocess
    try:
        p = subprocess.run([str(keytool), '-exportcert', '-alias', alias, '-keystore', str(keystore), '-storepass:file', str(password)], capture_output=True, timeout=30)
    except (OSError, subprocess.TimeoutExpired): raise ReleaseBlocked('Keystore certificate inspection failed') from None
    require(p.returncode == 0 and hashlib.sha256(p.stdout).hexdigest() == old['certificate'], 'Keystore certificate differs from previous Lab release')
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='.lab-sign-', dir=output.parent) as tmp:
        aligned = Path(tmp)/'intermediate-aligned.apk'
        signed = Path(tmp)/'candidate.apk'
        run([sdk['align'], '-P', '16', '4', candidate, aligned], 'Input APK alignment failed')
        command = [sdk['signer'], 'sign', '--ks', keystore, '--ks-key-alias', alias, '--ks-pass', 'file:'+str(password), '--v4-signing-enabled', 'false', '--out', signed, aligned]
        # PKCS12 uses the store password by default. A separate selector is optional.
        if os.environ.get('JARVIS_LAB_KEY_PASSWORD_FILE'):
            command[2:2] = ['--key-pass', 'file:'+os.environ['JARVIS_LAB_KEY_PASSWORD_FILE']]
        run(command, 'APK signing failed')
        digest = hashlib.sha256(signed.read_bytes()).hexdigest()
        report = verify_release(previous, signed, digest, build_ref)
        check_hash(candidate, input_hash)
        os.link(signed, output)  # atomic no-clobber, on the same filesystem
    report['file'] = output.name
    print(json.dumps(report, indent=2))

def main():
    p = Parser()
    p.add_argument('--apk', required=True, type=Path)
    p.add_argument('--previous', required=True, type=Path)
    p.add_argument('--output', required=True, type=Path)
    p.add_argument('--input-sha256', required=True)
    p.add_argument('--build-ref', required=True)
    a = p.parse_args()
    sign(a.apk,a.previous,a.output,a.input_sha256,a.build_ref)

if __name__ == '__main__':
    try: main()
    except (ReleaseBlocked, OSError, ValueError, KeyError) as error:
        print('RELEASE BLOCKED: '+(str(error) if isinstance(error,ReleaseBlocked) else 'Signing output unavailable'), file=sys.stderr)
        sys.exit(3)
