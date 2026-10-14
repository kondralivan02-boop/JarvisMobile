from pathlib import Path
import subprocess
out = Path(__file__).resolve().parent / "build/generated/pinned"
out.mkdir(parents=True, exist_ok=True)
repo = Path(__file__).resolve().parents[2]
blob = subprocess.check_output(["git", "-C", str(repo), "show", "a0f809afad99e8a3098df7eda86985d0afedca03:cell-research/android-memory/src/ExperienceJournal.kt"]).decode()
(out / "ExperienceJournal.kt").write_text(blob)
# Reuse verified provider-IV/AAD codec implementation, with a separate schema header.
start = blob.index("    private fun encrypt(clear:")
end = blob.index("    companion object", start)
codec = blob[start:end].replace("private fun encrypt", "fun encrypt").replace("private fun decrypt", "fun decrypt")
imports = "package io.jarvis.cell07.storagegate\nimport io.jarvis.mobile.cellresearch.CorruptExperienceJournal\nimport javax.crypto.Cipher\nimport javax.crypto.SecretKey\nimport javax.crypto.spec.GCMParameterSpec\n"
(out / "Cell07Cipher.kt").write_text(imports + "class Cell07Cipher(private val key: SecretKey) {\n" + codec.replace("policy.maxBytes", "65536") + 'companion object { private const val IV_BYTES = 12; private val HEADER = "CEL071-V1".toByteArray(Charsets.US_ASCII) }\n}\n')
for file in (repo / "cell-research/cell-07-memory-contract/src/main/kotlin").rglob("*.kt"):
    (out / file.name).write_bytes(file.read_bytes())
