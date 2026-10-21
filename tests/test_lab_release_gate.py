"""Release checks exercise real validation logic; SDK integration is separate."""
import hashlib
import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[1]

class ReleaseGateTest(unittest.TestCase):
    def gate(self):
        path = ROOT / 'scripts/verify_lab_release.py'
        self.assertTrue(path.is_file(), 'Mandatory Lab release gate is missing')
        spec = importlib.util.spec_from_file_location('lab_release_gate', path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        return module

    def metadata(self, **changes):
        value = dict(package='io.jarvis.mobile.lab', version=10, certificate='a'*64)
        value.update(changes)
        return value

    def test_compatible_same_or_higher_version(self):
        g = self.gate()
        for version in [9, 10]:
            g.validate_update(self.metadata(version=9), self.metadata(version=version), 'a'*64)

    def test_update_refuses_downgrade_wrong_package_and_certificate(self):
        g = self.gate()
        for mutation in [dict(version=8), dict(package='io.jarvis.mobile'), dict(certificate='b'*64)]:
            with self.assertRaises(g.ReleaseBlocked):
                g.validate_update(self.metadata(version=9), self.metadata(**mutation), 'a'*64)

    def test_reference_cannot_be_replaced_by_two_matching_wrong_certificates(self):
        g = self.gate()
        with self.assertRaises(g.ReleaseBlocked):
            g.validate_update(self.metadata(certificate='b'*64), self.metadata(certificate='b'*64), 'a'*64)

    def test_build_config_requires_empty_bindings_and_exact_build_ref(self):
        g = self.gate(); ref='c'*40
        config='\n'.join([
            '.field public static final APPLICATION_ID:Ljava/lang/String; = "io.jarvis.mobile.lab"',
            '.field public static final OWNER_DEVICE_SHA256:Ljava/lang/String; = ""',
            '.field public static final OWNER_ACCOUNT_SHA256:Ljava/lang/String; = ""',
            '.field public static final BUILD_REF:Ljava/lang/String; = "'+ref+'"'])
        g.validate_config(config, ref)
        for bad in [config.replace('OWNER_DEVICE_SHA256:Ljava/lang/String; = ""', 'OWNER_DEVICE_SHA256:Ljava/lang/String; = "bound"'), config.replace('OWNER_ACCOUNT_SHA256:Ljava/lang/String; = ""', 'OWNER_ACCOUNT_SHA256:Ljava/lang/String; = "bound"'), config.replace(ref, 'd'*40), config.replace('io.jarvis.mobile.lab', 'io.jarvis.mobile')]:
            with self.assertRaises(g.ReleaseBlocked): g.validate_config(bad, ref)

    def test_known_secret_material_and_key_containers_are_rejected(self):
        g = self.gate()
        for name, data in [('assets/signing.p12',b'not a real key'), ('assets/.env',b'X=1'), ('assets/test.txt',b'-----BEGIN PRIVATE KEY-----\n'+b'QUJD'*24+b'\n'+b'QUJD'*24+b'\n-----END PRIVATE KEY-----'), ('classes.dex',b'sk-proj-'+b'A'*50)]:
            with tempfile.TemporaryDirectory() as tmp:
                path=Path(tmp)/'candidate.apk'
                with zipfile.ZipFile(path,'w') as z: z.writestr(name,data)
                with self.assertRaises(g.ReleaseBlocked): g.scan_archive(path)

    def test_public_certificates_and_normal_assets_are_allowed(self):
        g = self.gate()
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/'candidate.apk'
            with zipfile.ZipFile(path,'w') as z:
                z.writestr('assets/root.pem','-----BEGIN CERTIFICATE-----\nQUJD\n-----END CERTIFICATE-----')
                z.writestr('assets/model.onnx',b'\x00\x01\x02')
            g.scan_archive(path)

    def test_model_name_in_text_license_is_not_an_api_key(self):
        g=self.gate()
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/'candidate.apk'
            with zipfile.ZipFile(path,'w') as z:
                z.writestr('assets/licenses/NOTICE.txt','Model: vosk-model-small-streaming-ru (Apache-2.0)')
            g.scan_archive(path)

    def test_binary_token_after_length_byte_still_blocks(self):
        g=self.gate()
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/'candidate.apk'
            with zipfile.ZipFile(path,'w') as z: z.writestr('classes.dex',b'A'+b'sk-proj-'+b'A'*50)
            with self.assertRaises(g.ReleaseBlocked): g.scan_archive(path)

    def test_hash_is_checked_against_an_external_expected_value(self):
        g=self.gate()
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)/'file'; p.write_bytes(b'actual bytes')
            self.assertEqual(g.check_hash(p,hashlib.sha256(b'actual bytes').hexdigest()),hashlib.sha256(b'actual bytes').hexdigest())
            with self.assertRaises(g.ReleaseBlocked): g.check_hash(p,'0'*64)

    def test_missing_arguments_do_not_report_a_release(self):
        self.gate()
        p=subprocess.run(['python3',str(ROOT/'scripts/verify_lab_release.py')],capture_output=True,text=True)
        self.assertNotEqual(p.returncode,0)
        self.assertIn('RELEASE BLOCKED',p.stdout+p.stderr)

    def test_signing_entry_also_fails_closed_without_arguments(self):
        p=subprocess.run(['python3',str(ROOT/'scripts/sign_lab_apk.py')],capture_output=True,text=True)
        self.assertNotEqual(p.returncode,0)
        self.assertIn('RELEASE BLOCKED',p.stdout+p.stderr)

    def test_build_entry_blocks_missing_baseline_before_any_tools(self):
        env=dict(os.environ)
        env.pop('JARVIS_LAB_PREVIOUS_APK',None)
        env['PATH']='/nonexistent'
        p=subprocess.run(['/bin/bash',str(ROOT/'scripts/build_lab.sh')],cwd=ROOT,env=env,capture_output=True,text=True)
        self.assertEqual(p.returncode,3)
        self.assertIn('RELEASE BLOCKED',p.stdout+p.stderr)

    def test_build_entry_cannot_copy_raw_assemble_output_as_release(self):
        source=(ROOT/'scripts/build_lab.sh').read_text()
        self.assertIn('python3 scripts/sign_lab_apk.py',source)
        self.assertNotIn('cp "$APK"',source)

    def test_compiled_operation_guards_cannot_disappear(self):
        g=self.gate()
        owner='.method public constructor <init>(Landroid/content/Context;)V\n.end method\n->LOCAL_APP:'
        markers=['ConfirmationTicketGate;->takeForDispatch(', 'AgentCommandCancellation;->isActive(', 'KeyguardManager;->isDeviceLocked(', 'KeyguardManager;->isKeyguardLocked(', 'Context;->checkSelfPermission(', 'local-app-v1:']
        engine='AndroidOperationAuthority;->requireNativeDispatch('
        g.validate_authority(owner,'\n'.join(markers),engine)
        for missing in markers:
            with self.assertRaises(g.ReleaseBlocked): g.validate_authority(owner,'\n'.join(x for x in markers if x!=missing),engine)
        with self.assertRaises(g.ReleaseBlocked): g.validate_authority(owner,'\n'.join(markers),'')

    def test_unconditional_device_identity_cannot_pass_apk_policy(self):
        g=self.gate()
        owner='.method public constructor <init>(Landroid/content/Context;)V\nnew-instance v0, Lio/jarvis/mobile/security/DeviceIdentity;\n.end method\n->LOCAL_APP:'
        with self.assertRaises(g.ReleaseBlocked): g.validate_authority(owner,'','')

    @unittest.skipUnless(os.environ.get('JARVIS_TEST_PREVIOUS_APK') and os.environ.get('JARVIS_TEST_DOWNGRADE_APK'), 'SDK-backed APK fixtures not provided')
    def test_existing_update_entry_rejects_real_signed_downgrade(self):
        p=subprocess.run(['bash','scripts/verify_lab_update.sh',os.environ['JARVIS_TEST_PREVIOUS_APK'],os.environ['JARVIS_TEST_DOWNGRADE_APK']],cwd=ROOT,capture_output=True,text=True)
        self.assertNotEqual(p.returncode,0,'Existing update verifier accepted a signed downgrade')
        self.assertIn('versionCode',p.stdout+p.stderr)

if __name__=='__main__': unittest.main()
