from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).parent
manifest=ET.parse(root/'app/src/main/AndroidManifest.xml').getroot()
ns='{http://schemas.android.com/apk/res/android}'
permissions=[p.attrib[ns+'name'] for p in manifest.findall('uses-permission')]
assert permissions==['android.permission.FOREGROUND_SERVICE','android.permission.POST_NOTIFICATIONS'],permissions
service=manifest.find('application/service')
assert service.attrib[ns+'exported']=='false'
assert service.attrib[ns+'foregroundServiceType']=='shortService'
code='\n'.join(p.read_text() for p in (root/'app/src/main/java').rglob('*.java'))
for forbidden in ['killBackgroundProcesses(', 'ProcessBuilder(', 'forceStopPackage(', 'HttpURLConnection', 'Socket(']:
 assert forbidden not in code,forbidden
s=(root/'app/src/main/java/org/a52/optimizer/DiagnosticService.java').read_text()
assert 'HandlerThread("a52-diagnostics")' in s
assert 'latestStartId = startId;' in s
assert 'count >= MAX_SAMPLES' not in s
assert 'plan.advance(' in s
assert 'worker.quitSafely()' in s
ui=(root/'app/src/main/java/org/a52/optimizer/MainActivity.java').read_text()
assert 'Intent.EXTRA_TEXT' not in ui
assert 'Intent.ACTION_CREATE_DOCUMENT' in ui
print('Static contracts: 16 PASS (structure only, not device evidence)')

mark=s[s.index('if(intent!=null && "mark_lag"'):s.index('final int token = ++generation')]
assert '++generation' not in mark and 'user_lag_mark' in mark
assert 'PendingIntent.FLAG_IMMUTABLE' in s
assert '.setAction("stop")' in s and '.setAction("mark_lag")' in s
assert 'getElapsedCpuTime()' in s and 'Runtime.getRuntime().totalMemory()' in s
assert 'requestPermissions' in ui and 'POST_NOTIFICATIONS' in ui
assert 'handler.removeCallbacks(endSession)' in s
print('Notification/metrics contracts: 6 PASS (static only)')
