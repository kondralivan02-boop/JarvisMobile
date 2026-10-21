"""Load-time integrity checks for Jarvis Weight Lab weight files.

A SHA-256 match proves the file bytes equal the digest listed in the committed
manifest. It does not prove quality, accuracy, safety, or owner approval.

The committed reference is ``trusted/manifest.json``. Its current approval
field is ``PENDING_OWNER_APPROVAL``: the digests were recorded by Cursor Agent,
not approved by Ivan. Only the owner may replace that file, in an explicit
reviewed commit. Training and eval code must not write anything under
``trusted/`` and must not refresh those digests. ``manifest_document`` returns
a dict and does not write a file.
"""
from __future__ import annotations

import hashlib
import json
import os
import shutil
import tempfile
import zipfile
from pathlib import Path

import numpy as np

REQUIRED_KEYS = ('W', 'b', 'vocabulary', 'labels')
FLOAT64 = np.dtype(np.float64)
POLICY_TEXT = (
    'Only the owner (Ivan) may update this committed file '
    '(research/weight_lab/trusted/manifest.json), and only by an explicit '
    'reviewed commit. Training code must never write this file. '
    'A SHA-256 match proves the weight-file bytes are unchanged. '
    'It does not prove quality, correctness, or safety.'
)


class WeightsIntegrityError(Exception):
    """Typed rejection. ``reason`` is a stable code; the message is for humans."""

    def __init__(self, reason: str, message: str):
        self.reason = reason
        super().__init__(f'{reason}: {message}')


def file_sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with open(path, 'rb') as handle:
        for chunk in iter(lambda: handle.read(1 << 16), b''):
            digest.update(chunk)
    return digest.hexdigest()


def manifest_document(entries: list) -> dict:
    """Return a manifest dict. This function does not write any file.

    The returned approval is ``PENDING_OWNER_APPROVAL``. Calling this function
    is not an owner approval, and it does not update ``trusted/manifest.json``.
    """
    return {
        'schema_version': 1,
        'owner': 'Ivan',
        'approval': 'PENDING_OWNER_APPROVAL',
        'recorded_by': 'manifest_document() caller, not an owner approval',
        'hash_proves': 'integrity_not_quality',
        'update_policy': POLICY_TEXT,
        'entries': list(entries),
    }


def _read_manifest(manifest_path: Path) -> dict:
    path = Path(manifest_path)
    if not path.is_file():
        raise WeightsIntegrityError('manifest_missing', f'trusted manifest not found: {path}')
    try:
        raw = path.read_text(encoding='utf-8')
        data = json.loads(raw)
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        raise WeightsIntegrityError('manifest_invalid', f'cannot read trusted manifest: {exc}') from exc
    if not isinstance(data, dict) or not isinstance(data.get('entries'), list):
        raise WeightsIntegrityError('manifest_invalid', 'manifest must be an object with an entries list')
    return data


def _names(arr: np.ndarray, what: str) -> tuple:
    if not isinstance(arr, np.ndarray) or arr.ndim != 1:
        raise WeightsIntegrityError('incompatible_schema', f'{what} must be a 1-d array of names')
    if arr.dtype.kind == 'O':
        raise WeightsIntegrityError('pickle_or_object_array', f'{what} is an object array')
    if arr.dtype.kind not in ('U', 'S'):
        raise WeightsIntegrityError('incompatible_schema', f'{what} dtype {arr.dtype} is not text')
    names = []
    for item in arr.tolist():
        if isinstance(item, bytes):
            names.append(item.decode('utf-8'))
        else:
            names.append(str(item))
    return tuple(names)


def load_arrays(path: Path) -> dict:
    """Parse an npz and enforce keys, float64, and finite values.

    Raises ``WeightsIntegrityError``. Does not check the owner hash.
    """
    path = Path(path)
    if not path.is_file():
        raise WeightsIntegrityError('missing_file', f'weights file not found: {path}')
    try:
        size = path.stat().st_size
    except OSError as exc:
        raise WeightsIntegrityError('unreadable', f'cannot stat weights file: {exc}') from exc
    if size == 0:
        raise WeightsIntegrityError('empty_file', 'weights file is empty')
    if not zipfile.is_zipfile(path):
        raise WeightsIntegrityError('corrupt_archive', 'weights file is not a numpy npz archive')
    try:
        with np.load(path, allow_pickle=False) as archive:
            keys = tuple(archive.keys())
            arrays = {key: np.copy(archive[key]) for key in keys}
    except WeightsIntegrityError:
        raise
    except ValueError as exc:
        message = str(exc).lower()
        if 'pickle' in message or 'object' in message:
            raise WeightsIntegrityError(
                'pickle_or_object_array', 'object or pickle arrays are refused') from exc
        raise WeightsIntegrityError('corrupt_archive', f'weights archive cannot be read: {exc}') from exc
    except (OSError, EOFError, zipfile.BadZipFile) as exc:
        raise WeightsIntegrityError(
            'corrupt_archive', f'weights archive is corrupt or truncated: {exc}') from exc
    missing = [key for key in REQUIRED_KEYS if key not in arrays]
    extra = [key for key in arrays if key not in REQUIRED_KEYS]
    if missing:
        raise WeightsIntegrityError('missing_key', f'missing keys: {missing}')
    if extra:
        raise WeightsIntegrityError('unexpected_key', f'unexpected keys: {extra}')
    weights, bias = arrays['W'], arrays['b']
    if weights.dtype == object or bias.dtype == object or weights.dtype.kind == 'O' or bias.dtype.kind == 'O':
        raise WeightsIntegrityError('pickle_or_object_array', 'object arrays are refused')
    if weights.dtype != FLOAT64 or bias.dtype != FLOAT64:
        raise WeightsIntegrityError(
            'invalid_dtype',
            f'W dtype {weights.dtype}, b dtype {bias.dtype}; float64 required')
    if not np.isfinite(weights).all() or not np.isfinite(bias).all():
        raise WeightsIntegrityError('invalid_weights', 'NaN or Inf in W or b')
    return arrays


def _same_names(actual: tuple, expected, what: str) -> None:
    if expected is None:
        return
    if tuple(expected) != tuple(actual):
        raise WeightsIntegrityError(
            'incompatible_schema', f'{what} names or order do not match')


def _check_structure(arrays: dict, *, expected_vocabulary, expected_labels, expected_shape) -> tuple:
    vocabulary = _names(arrays['vocabulary'], 'vocabulary')
    labels = _names(arrays['labels'], 'labels')
    weights, bias = arrays['W'], arrays['b']
    if weights.ndim != 2 or bias.ndim != 1 or weights.shape[1] != bias.shape[0]:
        raise WeightsIntegrityError(
            'incompatible_weights', 'W must be 2-d and b 1-d with one bias per class')
    if weights.shape[0] != len(vocabulary) or weights.shape[1] != len(labels):
        raise WeightsIntegrityError(
            'incompatible_weights',
            f'W shape {tuple(weights.shape)} does not match vocabulary ({len(vocabulary)}) '
            f'and labels ({len(labels)})')
    if expected_shape is not None:
        exp_w, exp_b = expected_shape
        if tuple(weights.shape) != tuple(exp_w) or tuple(bias.shape) != tuple(exp_b):
            raise WeightsIntegrityError(
                'incompatible_weights',
                f'W shape {tuple(weights.shape)} or b shape {tuple(bias.shape)} '
                f'does not match the model {tuple(exp_w)} / {tuple(exp_b)}')
    _same_names(vocabulary, expected_vocabulary, 'vocabulary')
    _same_names(labels, expected_labels, 'labels')
    return vocabulary, labels


def _matching_entry(manifest: dict, digest: str) -> dict:
    found = []
    for entry in manifest['entries']:
        if not isinstance(entry, dict) or not isinstance(entry.get('sha256'), str):
            continue
        if entry['sha256'].strip().lower() == digest:
            found.append(entry)
    if not found:
        raise WeightsIntegrityError(
            'integrity_hash_mismatch',
            'SHA-256 is not listed in the manifest. A hash proves integrity, not quality')
    return found[0]


def _check_entry(arrays: dict, entry: dict, vocabulary: tuple, labels: tuple) -> None:
    shapes = entry.get('shapes') or {}
    if 'W' in shapes and tuple(int(x) for x in shapes['W']) != tuple(arrays['W'].shape):
        raise WeightsIntegrityError('incompatible_weights', 'W shape does not match the manifest entry')
    if 'b' in shapes and tuple(int(x) for x in shapes['b']) != tuple(arrays['b'].shape):
        raise WeightsIntegrityError('incompatible_weights', 'b shape does not match the manifest entry')
    if 'labels' in entry:
        _same_names(labels, entry['labels'], 'manifest label')
    if 'vocabulary' in entry:
        _same_names(vocabulary, entry['vocabulary'], 'manifest vocabulary')
    keys = entry.get('keys')
    if keys is not None and tuple(keys) != REQUIRED_KEYS:
        raise WeightsIntegrityError('unexpected_key', 'manifest entry key list is not the required set')


def verify_weight_binding(weights, bias, trust=None) -> dict:
    """Compare loaded arrays with the signed binding when that binding is active.

    A pending lab key does not enforce the binding and does not accept new
    weights. It also must not hide a binding that is already signed, or a
    history that already records an activation. An active binding must name
    the same digest as the checkpoint.
    """
    import owner_confirmation as confirm
    import acceptance

    context = trust or confirm.default_trust()
    key = confirm.load_public_key(context)
    binding_document = confirm._read_json(Path(context.binding_path))
    checkpoint_document = confirm._read_json(Path(context.checkpoint_path))
    history = confirm.checkpoint_history_activity(context)
    binding_active = confirm.binding_claims_active(binding_document)
    checkpoint_active = confirm.checkpoint_claims_active(checkpoint_document)
    ledger_report = confirm.ledger_directory_report(context)
    if ledger_report['status'] == 'downgrade':
        raise WeightsIntegrityError(
            'trust_downgrade',
            'a ledger directory is present, but the four chains are not one intact hash chain')
    if ledger_report['status'] == 'intact' and ledger_report['past_genesis'] and (
            not binding_active or not checkpoint_active or not key['usable']):
        raise WeightsIntegrityError(
            'trust_downgrade',
            'ledger chains have records past genesis, so a missing or pending file cannot skip the binding')
    if confirm.ledger_has_checkpoint_events(context) and (
            not binding_active or not checkpoint_active or history != 'active' or not key['usable']):
        raise WeightsIntegrityError(
            'trust_downgrade',
            'a ledger chain still records a checkpoint, so a missing or pending file cannot skip the binding')
    if history == 'active' and (not binding_active or not checkpoint_active or not key['usable']):
        raise WeightsIntegrityError(
            'trust_downgrade',
            'checkpoint history records an activation, so a missing or pending file cannot skip the binding')
    if history == 'broken' and (binding_active or checkpoint_active):
        raise WeightsIntegrityError(
            'trust_downgrade',
            'a broken checkpoint history cannot hide an active binding or checkpoint')
    if (binding_active or checkpoint_active) and not key['usable']:
        raise WeightsIntegrityError(
            'trust_downgrade',
            'a pending, missing, or broken key cannot downgrade an active binding')
    if not key['usable']:
        return {
            'enforced': False,
            'status': 'pending',
            'reason': key.get('reason') or 'owner_confirmation_unavailable',
        }
    checkpoint = confirm._load_checkpoint(context, key['public'])
    binding = confirm._load_binding(context, key['public'])
    if not checkpoint['ok'] or not binding['ok']:
        raise WeightsIntegrityError(
            'weight_binding_mismatch',
            'the signed checkpoint or the weight binding does not verify')
    if (binding['checkpoint_hash'] != checkpoint['hash']
            or binding['sequence'] != checkpoint['sequence']
            or binding['weights_sha256'] != checkpoint['weights_sha256']):
        raise WeightsIntegrityError(
            'weight_binding_mismatch',
            'the weight binding does not match the signed checkpoint')
    digest = acceptance.weights_digest(weights, bias)
    if digest != binding['weights_sha256'] or digest != checkpoint['weights_sha256']:
        raise WeightsIntegrityError(
            'weight_binding_mismatch',
            'loaded weights do not match the signed checkpoint and binding')
    return {'enforced': True, 'status': 'bound', 'reason': None, 'weights_sha256': digest}


def enforce_loaded_weights(weights, bias, *, target=None, checkpoint_dir=None, trust=None) -> dict:
    """Check the binding. On mismatch, roll back to the last verified file when one exists."""
    try:
        return verify_weight_binding(weights, bias, trust=trust)
    except WeightsIntegrityError as exc:
        rolled = False
        if (exc.reason in ('weight_binding_mismatch', 'trust_downgrade')
                and target is not None and checkpoint_dir is not None):
            manifest = Path(__file__).resolve().parent / 'trusted' / 'manifest.json'
            try:
                rollback_to_last_verified(
                    target, checkpoint_dir, manifest, trust=trust)
                rolled = True
            except WeightsIntegrityError:
                rolled = False
        raise WeightsIntegrityError(
            exc.reason,
            f'{exc}. rolled_back={rolled}') from None


def load_verified(path, manifest_path, *, expected_vocabulary=None, expected_labels=None,
                  expected_shape=None, trust=None) -> dict:
    """Load arrays that match the model schema and a manifest hash.

    Raises ``WeightsIntegrityError`` with a stable ``reason``. Structural
    failures are reported before the hash so a truncated archive is not
    described as a hash mismatch.
    """
    arrays = load_arrays(path)
    vocabulary, labels = _check_structure(
        arrays,
        expected_vocabulary=expected_vocabulary,
        expected_labels=expected_labels,
        expected_shape=expected_shape,
    )
    digest = file_sha256(path)
    manifest = _read_manifest(Path(manifest_path))
    entry = _matching_entry(manifest, digest)
    _check_entry(arrays, entry, vocabulary, labels)
    binding = verify_weight_binding(arrays['W'], arrays['b'], trust=trust)
    return {
        'W': arrays['W'],
        'b': arrays['b'],
        'vocabulary': vocabulary,
        'labels': labels,
        'sha256': digest,
        'hash_proves': 'integrity_not_quality',
        'weight_binding': binding['status'],
    }


def inspect_weights(path, manifest_path, **kwargs) -> dict:
    """Never raises. Inference uses this so a bad file cannot traceback."""
    rollback_checkpoint_dir = kwargs.pop('rollback_checkpoint_dir', None)
    rollback_target = kwargs.pop('rollback_target', None)
    try:
        loaded = load_verified(path, manifest_path, **kwargs)
    except WeightsIntegrityError as exc:
        rolled = False
        if (exc.reason in ('weight_binding_mismatch', 'trust_downgrade')
                and rollback_checkpoint_dir and rollback_target):
            try:
                rollback_to_last_verified(
                    rollback_target, rollback_checkpoint_dir, manifest_path, **kwargs)
                rolled = True
            except WeightsIntegrityError:
                rolled = False
        return {
            'ok': False,
            'status': 'REJECT',
            'reason': exc.reason,
            'message': str(exc),
            'authorized': False,
            'rolled_back': rolled,
        }
    except Exception as exc:
        return {
            'ok': False,
            'status': 'REJECT',
            'reason': 'corrupt_archive',
            'message': f'{type(exc).__name__}: {exc}',
            'authorized': False,
        }
    loaded['ok'] = True
    return loaded


def describe_trusted_entry(path, name=None) -> dict:
    """Describe a structurally valid file. Does not write the owner manifest."""
    path = Path(path)
    arrays = load_arrays(path)
    vocabulary, labels = _check_structure(
        arrays, expected_vocabulary=None, expected_labels=None, expected_shape=None)
    return {
        'name': name or path.name,
        'sha256': file_sha256(path),
        'hash_proves': 'integrity_not_quality',
        'keys': list(REQUIRED_KEYS),
        'dtypes': {'W': 'float64', 'b': 'float64'},
        'shapes': {
            'W': [int(x) for x in arrays['W'].shape],
            'b': [int(x) for x in arrays['b'].shape],
        },
        'labels': list(labels),
        'vocabulary': list(vocabulary),
    }


def record_verified_checkpoint(source, checkpoint_dir, manifest_path, *, trust=None, **kwargs) -> Path:
    """Copy ``source`` only after ``load_verified`` succeeds. Does not edit the manifest."""
    dest = refuse_trusted_output(Path(checkpoint_dir) / 'last_verified.npz')
    temporary = refuse_trusted_output(Path(checkpoint_dir) / 'last_verified.npz.tmp')
    meta_path = refuse_trusted_output(Path(checkpoint_dir) / 'last_verified.json')
    source = Path(source)
    load_verified(source, manifest_path, trust=trust, **kwargs)
    dest.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, temporary)
    temporary.replace(dest)
    meta = {
        'sha256': file_sha256(dest),
        'source_name': source.name,
        'hash_proves': 'integrity_not_quality',
        'note': 'Copied only after load_verified. This does not modify the owner manifest.',
    }
    atomic_write_text(meta_path, json.dumps(meta, ensure_ascii=False, indent=2) + '\n')
    return dest


def _absolute_lexical(path) -> Path:
    raw = Path(os.path.expanduser(str(path)))
    if not raw.is_absolute():
        raw = Path.cwd() / raw
    return Path(os.path.abspath(os.path.normpath(str(raw))))


def output_targets_trusted(path) -> bool:
    """True when ``path`` would land under ``research/weight_lab/trusted``.

    Checks the lexical path and the symlink-resolved path. A directory component
    named ``trusted`` in any letter case, a trailing slash, ``..`` that enters
    that directory, and a symlink that points into it are all matches.
    ``/tmp/trusted`` is not this directory.
    """
    root = Path(__file__).resolve().parent
    trusted = root / 'trusted'

    def named_component(candidate: Path) -> bool:
        try:
            relative = candidate.relative_to(root)
        except ValueError:
            return False
        parts = [part.lower() for part in relative.parts]
        if not parts:
            return False
        if parts == ['trusted']:
            return True
        return 'trusted' in parts[:-1]

    lexical = _absolute_lexical(path)
    resolved = Path(os.path.expanduser(str(path)))
    if not resolved.is_absolute():
        resolved = Path.cwd() / resolved
    resolved = resolved.resolve()
    if named_component(lexical) or named_component(resolved):
        return True
    real_trusted = trusted.resolve()
    for candidate in (lexical, resolved):
        if candidate == trusted or candidate == real_trusted:
            return True
        if candidate.is_relative_to(trusted) or candidate.is_relative_to(real_trusted):
            return True
    return False


def _trusted_files():
    trusted = Path(__file__).resolve().parent / 'trusted'
    if not trusted.is_dir():
        return
    for dirpath, dirnames, filenames in os.walk(trusted, followlinks=False):
        dirnames[:] = [
            name for name in dirnames if not (Path(dirpath) / name).is_symlink()
        ]
        for name in filenames:
            yield Path(dirpath) / name


def output_aliases_trusted_file(path) -> bool:
    """True when ``path`` is the same inode as a file under ``trusted/``.

    ``Path.resolve`` does not follow hard links, so a lexical check misses a
    pre-created link to ``trusted/manifest.json``. This compares
    ``os.path.samefile`` and ``(st_dev, st_ino)``. A link count above 1 is
    checked the same way. An unrelated file with ``st_nlink > 1`` is not a match.
    """
    raw = Path(os.path.expanduser(str(path)))
    if not raw.is_absolute():
        raw = Path.cwd() / raw
    if not raw.exists():
        return False
    try:
        stat = raw.stat()
    except OSError:
        return False
    for trusted_file in _trusted_files():
        try:
            trusted_stat = trusted_file.stat()
        except OSError:
            continue
        same_inode = (stat.st_dev, stat.st_ino) == (trusted_stat.st_dev, trusted_stat.st_ino)
        try:
            same_name = os.path.samefile(raw, trusted_file)
        except OSError:
            same_name = False
        if stat.st_nlink > 1 and (same_name or same_inode):
            return True
        if same_name or same_inode:
            return True
    return False


def refuse_trusted_output(path) -> Path:
    """Return the resolved output path, or refuse a write onto trusted bytes."""
    if output_targets_trusted(path) or output_aliases_trusted_file(path):
        raise WeightsIntegrityError(
            'trusted_output_forbidden',
            'refusing an output path inside the trusted reference directory '
            'or a hard link to a file there')
    raw = Path(os.path.expanduser(str(path)))
    if not raw.is_absolute():
        raw = Path.cwd() / raw
    return raw.resolve()


def prepare_output_path(path) -> Path:
    """Create the parent of an allowed output path. Does not touch ``trusted/``."""
    target = refuse_trusted_output(path)
    if output_targets_trusted(target.parent) or output_aliases_trusted_file(target.parent):
        raise WeightsIntegrityError(
            'trusted_output_forbidden',
            'refusing an output path inside the trusted reference directory '
            'or a hard link to a file there')
    target.parent.mkdir(parents=True, exist_ok=True)
    return target


def _replace_new_file(temporary: Path, target: Path) -> None:
    """Publish ``temporary`` as ``target`` without truncating an existing inode."""
    with open(temporary, 'rb') as handle:
        os.fsync(handle.fileno())
    os.replace(temporary, target)


def atomic_write_text(path, text: str) -> Path:
    """Write text via a temp file and ``os.replace``. Refuses trusted aliases."""
    target = prepare_output_path(path)
    fd, name = tempfile.mkstemp(prefix='.wl-', suffix='.tmp', dir=target.parent)
    temporary = Path(name)
    try:
        with os.fdopen(fd, 'w', encoding='utf-8') as handle:
            handle.write(text)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary, target)
    except Exception:
        temporary.unlink(missing_ok=True)
        raise
    return target


def atomic_savez(path, **arrays) -> Path:
    """Write an npz via a temp file and ``os.replace``. Refuses trusted aliases."""
    target = prepare_output_path(path)
    fd, name = tempfile.mkstemp(prefix='.wl-', suffix='.npz', dir=target.parent)
    os.close(fd)
    temporary = Path(name)
    try:
        np.savez(temporary, **arrays)
        _replace_new_file(temporary, target)
    except Exception:
        temporary.unlink(missing_ok=True)
        raise
    return target


def rollback_to_last_verified(target, checkpoint_dir, manifest_path, *, trust=None, **kwargs) -> Path:
    """Replace ``target`` with the last checkpoint that still verifies. Does not edit the manifest."""
    target = refuse_trusted_output(target)
    source = Path(checkpoint_dir) / 'last_verified.npz'
    if not source.is_file():
        raise WeightsIntegrityError('no_checkpoint', 'no verified checkpoint to roll back to')
    load_verified(source, manifest_path, trust=trust, **kwargs)
    if not target.parent.is_dir():
        raise WeightsIntegrityError(
            'missing_file', f'rollback target directory does not exist: {target.parent}')
    temporary = target.with_suffix(target.suffix + '.rollback')
    shutil.copyfile(source, temporary)
    temporary.replace(target)
    return target
