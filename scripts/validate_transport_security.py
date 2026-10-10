#!/usr/bin/env python3
"""Static regression checks for JarvisMobile transport/authentication boundaries.

This does not perform an MITM penetration test or validate Android's TLS stack.
Run with: python3 scripts/validate_transport_security.py
"""
from pathlib import Path
from urllib.parse import urlsplit
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app/src/main/java/io/jarvis/mobile"
errors = []


def check(condition: bool, message: str) -> None:
    if not condition:
        errors.append(message)


def source(relative: str) -> str:
    return (JAVA / relative).read_text(encoding="utf-8")


client = source("openai/OpenAiClient.kt")
auth = source("openai/OpenAiAuthManager.kt")
jwks = source("openai/JwksValidator.kt")
loopback = source("openai/LoopbackCallbackServer.kt")
vault = source("storage/TokenVault.kt")
network_code = (client, auth, jwks, loopback)

# External auth and inference endpoints must retain their HTTPS scheme.
for endpoint, body in (
    ("https://api.openai.com/v1/models", client),
    ("https://api.openai.com/v1/responses", client),
    ("https://auth.openai.com/api/accounts/authorize", auth),
    ("https://auth.openai.com/api/accounts/oauth/token", auth),
    ("https://auth.openai.com/.well-known/jwks.json", jwks),
):
    check(endpoint in body, f"Missing expected HTTPS endpoint: {endpoint}")

# A plain HTTP URL is permitted solely for the OAuth callback on this device.
for path in (JAVA / "openai").glob("*.kt"):
    body = path.read_text(encoding="utf-8")
    for item in re.findall(r'https?://[^"\s]+', body):
        if item.startswith("http://"):
            check(urlsplit(item).hostname == "127.0.0.1",
                  f"Non-loopback cleartext endpoint in {path.name}: {item[:90]}")

# Do not introduce code that bypasses the Android trust store/hostname checks.
unsafe_tls_tokens = (
    "X509TrustManager", "checkServerTrusted", "setHostnameVerifier(",
    "HostnameVerifier(", "setSSLSocketFactory(", "SSLContext.setDefault(",
    "trustAllCerts", "ALLOW_ALL_HOSTNAME_VERIFIER",
)
for label, body in (("client", client), ("auth", auth), ("jwks", jwks)):
    for token in unsafe_tls_tokens:
        check(token not in body, f"{label}: custom TLS bypass requires security review: {token}")

# Check OAuth's loopback surface and cryptographic binding to the login attempt.
check('getByName("127.0.0.1")' in loopback,
      "OAuth callback listener must be loopback-only")
check('callback["state"] == state' in auth,
      "OAuth callback state must be verified")
check('"code_challenge_method" to "S256"' in auth
      and '"code_verifier" to verifier' in auth,
      "OAuth authorization-code exchange must retain PKCE S256")
check('require(alg == "RS256")' in jwks
      and "verifier.verify(" in jwks
      and 'payload.optString("iss") == ISSUER' in jwks,
      "OpenAI ID tokens must retain signature and issuer checks")
check('AES/GCM/NoPadding' in vault and '"AndroidKeyStore"' in vault,
      "Saved session credentials must retain AndroidKeyStore authenticated encryption")

ns = "{http://schemas.android.com/apk/res/android}"
manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
app = manifest.find("application")
check(app is not None, "Android application declaration missing")
if app is not None:
    check(app.get(ns + "allowBackup") == "false",
          "Android backup must not expose application credentials")
    check(app.get(ns + "usesCleartextTraffic") != "true",
          "Cleartext network traffic must not be enabled globally")
    check(app.get(ns + "debuggable") != "true",
          "Release manifest must not force Android debuggable=true")
    for name in (
        ".vision.ScreenCaptureService",
        ".voice.VoiceForegroundService",
        ".notifications.JarvisNotificationListenerService",
    ):
        service = next(
            (node for node in app.findall("service")
             if node.get(ns + "name") == name), None
        )
        check(service is not None and service.get(ns + "exported") == "false",
              f"Sensitive Android service must remain non-exported: {name}")

if errors:
    print("\n".join("FAIL: " + error for error in errors), file=sys.stderr)
    raise SystemExit(1)

print("Transport security source contracts OK (static only, MITM not tested)")
