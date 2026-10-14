"""Actual fresh JVM processes; host AES only, never Android runtime evidence."""
import pathlib
import signal
import subprocess
import sys
import time
jar, root = sys.argv[1:]
pathlib.Path(root).mkdir()
main = 'io.jarvis.cell07.storagegate.ProcessRecoveryHostKt'
def command(*args):
    return ['java', '-cp', jar, main, root, *args]
passed = 0
for mode in ['READ', 'OFF', 'DELETE', 'WIPE', 'INTERRUPTED', 'TAMPERED', 'MISSING_KEY']:
    directory = pathlib.Path(root, mode)
    process = subprocess.Popen(command('prepare', mode), stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    try:
        deadline = time.monotonic() + 15
        while not (directory / 'ready').exists():
            if process.poll() is not None:
                out, err = process.communicate()
                raise AssertionError(f'{mode} prepare exited early: {out} {err}')
            if time.monotonic() > deadline:
                raise AssertionError(f'{mode} prepare timed out')
            time.sleep(0.05)
        process.kill()  # SIGKILL, not Activity recreation or graceful close.
        process.communicate(timeout=5)
        assert process.returncode == -signal.SIGKILL
        for _ in range(2):
            result = subprocess.run(command('verify', mode), capture_output=True, text=True, timeout=15)
            assert result.returncode == 0, result.stdout + result.stderr
            assert f'CELL072_VERIFIED {mode}' in result.stdout, result.stdout
        passed += 1
        print(f'HOST PASS: SIGKILL → fresh JVM → {mode} → repeated verify', flush=True)
    finally:
        if process.poll() is None:
            process.kill(); process.communicate(timeout=5)
        subprocess.run(command('cleanup', mode), check=True, capture_output=True, text=True, timeout=15)
for case in ['same_process', 'prepare_collision', 'no_checkpoint', 'timeout']:
    result = subprocess.run(command('negative', case), capture_output=True, text=True, timeout=15)
    assert result.returncode == 0, result.stdout + result.stderr
    assert 'HOST NEGATIVE PASS' in result.stdout
    passed += 1
    print(f'HOST PASS: reject {case}', flush=True)
print(f'CELL-07.2 HOST: {passed} PASS; Android/AndroidKeyStore NOT RUN')
