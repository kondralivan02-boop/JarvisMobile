from pathlib import Path
import xml.etree.ElementTree as ET

root = Path(__file__).parent
ns = '{http://schemas.android.com/apk/res/android}'
manifest = ET.parse(root / 'app/src/main/AndroidManifest.xml').getroot()
permissions = {p.get(ns+'name') for p in manifest.findall('uses-permission')}
assert permissions == {'android.permission.QUERY_ALL_PACKAGES', 'android.permission.GET_ACCOUNTS', 'android.permission.USE_BIOMETRIC'}
assert 'android.permission.INTERNET' not in permissions
provider = manifest.find('application/provider')
assert provider.get(ns+'exported') == 'false' and provider.get(ns+'grantUriPermissions') == 'true'
sources = '\n'.join(p.read_text() for p in (root / 'app/src/main/java').rglob('*.kt'))
for forbidden in ('Runtime.getRuntime', 'ProcessBuilder', 'java.net.', 'HttpURLConnection', 'requestPermissions(', 'getAuthToken(', '.account.name', '.getPassword(', 'setApplicationEnabledSetting(', 'setComponentEnabledSetting(', 'Settings.Secure.put', 'Settings.Global.put', 'createScreenCaptureIntent(', 'createSession(', 'startService(', 'startForegroundService(', 'openCamera(', 'startListening(', '.speak('):
    assert forbidden not in sources, forbidden
for module in ('CommonDeviceDiagnostics', 'PackageDiagnostics', 'GoogleMicroGDiagnostics', 'HuaweiDiagnostics', 'SamsungDiagnostics', 'AndroidServicesDiagnostics', 'PermissionDiagnostics', 'HardwareDiagnostics', 'ReportExporter'):
    assert (root / f'app/src/main/java/io/devicediag/{module}.kt').is_file(), module
assert 'НЕВОЗМОЖНО ДОКАЗАТЬ БЕЗ SHELL/СИСТЕМНЫХ ПРАВ' in sources
assert 'Intent.ACTION_CREATE_DOCUMENT' in sources
assert 'clipData = ClipData.newRawUri("DeviceDiag", uri)' in sources
assert 'addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)' in sources
assert '.setClipData(' not in sources
assert 'accounts.groupingBy { it.type }' in sources
print('DeviceDiag safety/structure: PASS (static source checks)')
