"""Owner confirmation for Weight Lab labels.

A caller string such as ``owner_labelled``, ``verified``, or ``owner`` is not
confirmation. Confirmation is an Ed25519 signature over the canonical JSON
object ``{phrase, label, dataset_version, id}``. The learning code verifies
that signature with a public key. It never holds the private key.

The public key that ships in ``trusted/`` is ``PENDING_OWNER_APPROVAL`` and
has no key bytes. Until Ivan installs his own public key and sets approval to
``APPROVED``, signature checks are unavailable and no weight update is accepted.
This file is not Android OwnerGate and grants no device authority.

Threat model for the ledger
---------------------------
An attacker who can edit ``ledger/`` (the learning process, a test, or a
deleted file) must not be able to erase, shorten, or replace history and then
have a new weight update accepted.

What is signed: one checkpoint, under the owner key, covering the length and
head hash of each of the four chains (audit, confirmed, quarantine, rejected).
The checkpoint file for the lab lives in ``trusted/``. Training code cannot
write that directory. A hash chain by itself is not the anchor: deleting the
whole file would otherwise start a fresh chain.

What a valid checkpoint guarantees: the checkpointed prefix of each chain is
exactly the history the owner signed. Deletion, truncation below that prefix,
and substitution of that prefix fail verification, and acceptance is refused.
Rows after the prefix are not trusted evidence. Rejected and quarantined rows
are never written to the confirmed chain.

What this does not guarantee: an attacker who can replace both the public key
and the checkpoint (the trust root) can install a different anchor. That
change is outside the learning-code write API and would show up as a diff
under ``trusted/``. Pending approval means the anchor is off, not that a
Cursor Agent key stands in for Ivan. No private key is generated for the
committed files.
"""
from __future__ import annotations

import hashlib
import json
import os
from dataclasses import dataclass
from pathlib import Path

import ed25519
import weights_integrity as wi

DATASET_VERSION = 'weight-lab-20261021'
PURPOSE_KEY = 'weight_lab_label_confirmation_only'
PURPOSE_CHECKPOINT = 'weight_lab_ledger_checkpoint_only'
STORES = ('audit', 'confirmed', 'quarantine', 'rejected')
GENESIS_PREV = '0' * 64

_PACKAGE = Path(__file__).resolve().parent
DEFAULT_LEDGER_DIR = _PACKAGE / 'ledger'
DEFAULT_KEY_PATH = _PACKAGE / 'trusted' / 'owner_confirmation_key.json'
DEFAULT_CHECKPOINT_PATH = _PACKAGE / 'trusted' / 'ledger_checkpoint.json'

CALLER_STAMPS_THAT_ARE_NOT_CONFIRMATION = frozenset({
    'owner_labelled', 'verified', 'owner',
})


class ConfirmationError(Exception):
    def __init__(self, reason: str, message: str):
        self.reason = reason
        super().__init__(f'{reason}: {message}')


def canonical_json_bytes(document: dict) -> bytes:
    """UTF-8 JSON, sorted keys, no extra whitespace. This is the signed form."""
    return json.dumps(
        document, ensure_ascii=False, sort_keys=True, separators=(',', ':'),
    ).encode('utf-8')


def confirmation_message(phrase: str, label: str, dataset_version: str, nonce: str) -> bytes:
    return canonical_json_bytes({
        'dataset_version': str(dataset_version),
        'id': str(nonce),
        'label': str(label),
        'phrase': str(phrase),
    })


def payload_hash(phrase: str, label: str, dataset_version: str, nonce: str) -> str:
    return hashlib.sha256(
        confirmation_message(phrase, label, dataset_version, nonce)).hexdigest()


@dataclass(frozen=True)
class TrustContext:
    """Public paths only. No private key."""

    ledger_dir: Path
    key_path: Path
    checkpoint_path: Path
    dataset_version: str = DATASET_VERSION

    def __post_init__(self):
        object.__setattr__(self, 'ledger_dir', Path(self.ledger_dir))
        object.__setattr__(self, 'key_path', Path(self.key_path))
        object.__setattr__(self, 'checkpoint_path', Path(self.checkpoint_path))


def default_trust() -> TrustContext:
    """The lab anchor. Pending until the owner approves a public key."""
    return TrustContext(DEFAULT_LEDGER_DIR, DEFAULT_KEY_PATH, DEFAULT_CHECKPOINT_PATH)


def _record_hash(record_without_hash: dict) -> str:
    return hashlib.sha256(canonical_json_bytes(record_without_hash)).hexdigest()


def _store_path(context: TrustContext, store: str) -> Path:
    if store not in STORES:
        raise ConfirmationError('ledger_store', f'unknown ledger store {store}')
    return Path(context.ledger_dir) / f'{store}.jsonl'


def _genesis(chain_id: str, store: str) -> dict:
    body = {
        'chain_id': chain_id,
        'index': 0,
        'kind': 'genesis',
        'prev_hash': GENESIS_PREV,
        'store': store,
    }
    body['record_hash'] = _record_hash(body)
    return body


def _read_json(path: Path) -> dict | None:
    if not path.is_file():
        return None
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
    except (OSError, UnicodeError, json.JSONDecodeError):
        return None
    return data if isinstance(data, dict) else None


def load_public_key(context: TrustContext) -> dict:
    """Describe the key file. ``usable`` is true only for an approved key."""
    document = _read_json(Path(context.key_path))
    result = {
        'usable': False,
        'reason': 'owner_confirmation_unavailable',
        'public': b'',
        'test_only': False,
        'approval': None,
    }
    if document is None:
        return result
    result['approval'] = document.get('approval')
    result['test_only'] = document.get('test_only') is True
    if document.get('purpose') != PURPOSE_KEY or document.get('not_android_ownergate') is not True:
        result['reason'] = 'owner_confirmation_unavailable'
        return result
    if document.get('approval') != 'APPROVED' or document.get('algorithm') != 'Ed25519':
        result['reason'] = 'owner_confirmation_unavailable'
        return result
    hex_key = document.get('public_key_hex')
    if not isinstance(hex_key, str) or len(hex_key) != 64:
        result['reason'] = 'owner_confirmation_unavailable'
        return result
    try:
        public = bytes.fromhex(hex_key)
    except ValueError:
        result['reason'] = 'owner_confirmation_unavailable'
        return result
    if len(public) != 32:
        result['reason'] = 'owner_confirmation_unavailable'
        return result
    result['usable'] = True
    result['reason'] = None
    result['public'] = public
    return result


def _checkpoint_message(unsigned: dict) -> bytes:
    return canonical_json_bytes(unsigned)


def _load_checkpoint(context: TrustContext, public: bytes) -> dict:
    document = _read_json(Path(context.checkpoint_path))
    if document is None:
        return {'ok': False, 'reason': 'checkpoint_missing'}
    if (document.get('purpose') != PURPOSE_CHECKPOINT
            or document.get('not_android_ownergate') is not True
            or document.get('approval') != 'APPROVED'
            or document.get('algorithm') != 'Ed25519'):
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    signature = document.get('signature')
    if not isinstance(signature, str):
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    unsigned = {key: value for key, value in document.items() if key != 'signature'}
    try:
        signature_bytes = bytes.fromhex(signature)
    except ValueError:
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    if not ed25519.verify(public, _checkpoint_message(unsigned), signature_bytes):
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    stores = document.get('stores')
    if not isinstance(stores, dict) or document.get('chain_id') is None:
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    if document.get('dataset_version') != context.dataset_version:
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    covered = {}
    for name in STORES:
        entry = stores.get(name)
        if not isinstance(entry, dict):
            return {'ok': False, 'reason': 'checkpoint_invalid'}
        length = entry.get('length')
        head = entry.get('head')
        if not isinstance(length, int) or length < 1 or not isinstance(head, str) or len(head) != 64:
            return {'ok': False, 'reason': 'checkpoint_invalid'}
        covered[name] = {'length': length, 'head': head}
    return {
        'ok': True,
        'reason': None,
        'chain_id': str(document['chain_id']),
        'stores': covered,
    }


def _parse_chain(path: Path, chain_id: str, store: str) -> dict:
    if not path.is_file():
        return {'ok': False, 'reason': 'ledger_deleted', 'records': []}
    records = []
    try:
        text = path.read_text(encoding='utf-8')
    except (OSError, UnicodeError):
        return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
    if text == '':
        return {'ok': False, 'reason': 'ledger_deleted', 'records': []}
    for line_number, line in enumerate(text.splitlines(), start=1):
        if not line.strip():
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        try:
            item = json.loads(line)
        except json.JSONDecodeError:
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        if not isinstance(item, dict) or 'record_hash' not in item:
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        claimed = item['record_hash']
        unsigned = {key: value for key, value in item.items() if key != 'record_hash'}
        if _record_hash(unsigned) != claimed:
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        if item.get('chain_id') != chain_id or item.get('store') != store:
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        if item.get('index') != line_number - 1:
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        expected_prev = GENESIS_PREV if line_number == 1 else records[-1]['record_hash']
        if item.get('prev_hash') != expected_prev:
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        if line_number == 1 and item.get('kind') != 'genesis':
            return {'ok': False, 'reason': 'ledger_substituted', 'records': []}
        records.append(item)
    return {'ok': True, 'reason': None, 'records': records}


@dataclass
class LedgerView:
    available: bool
    intact: bool
    ahead: bool
    reason: str | None
    presented: list
    confirmed: list
    used_ids: dict


def _label_index(label_name: str, label_names) -> int | None:
    try:
        return tuple(label_names).index(label_name)
    except ValueError:
        return None


def _rows_from_record(record: dict, label_names) -> list:
    body = record.get('body')
    if not isinstance(body, dict):
        return []
    rows = body.get('rows')
    if not isinstance(rows, list):
        return []
    found = []
    for row in rows:
        if not isinstance(row, dict):
            continue
        name = row.get('label')
        if not isinstance(name, str):
            continue
        index = _label_index(name, label_names)
        if index is None:
            continue
        found.append((str(row.get('phrase')), index))
    return found


def inspect_ledger(context: TrustContext | None = None, label_names=('volume', 'timer', 'flashlight')) -> LedgerView:
    """Read the anchor. Does not create or modify a file."""
    context = context or default_trust()
    key = load_public_key(context)
    empty = LedgerView(False, False, False, 'owner_confirmation_unavailable', [], [], {})
    if not key['usable']:
        return empty
    checkpoint = _load_checkpoint(context, key['public'])
    if not checkpoint['ok']:
        return LedgerView(True, False, False, checkpoint['reason'], [], [], {})
    ahead = False
    parsed = {}
    for store in STORES:
        chain = _parse_chain(_store_path(context, store), checkpoint['chain_id'], store)
        if not chain['ok']:
            return LedgerView(True, False, False, chain['reason'], [], [], {})
        records = chain['records']
        covered = checkpoint['stores'][store]
        if len(records) < covered['length']:
            return LedgerView(True, False, False, 'ledger_truncated', [], [], {})
        if records[covered['length'] - 1]['record_hash'] != covered['head']:
            return LedgerView(True, False, False, 'ledger_substituted', [], [], {})
        if len(records) > covered['length']:
            ahead = True
        parsed[store] = records
    presented = []
    for record in parsed['audit']:
        if record.get('kind') == 'genesis':
            continue
        body = record.get('body') if isinstance(record.get('body'), dict) else {}
        for row in body.get('caller_rows') or []:
            if not isinstance(row, dict) or 'phrase' not in row or 'label_index' not in row:
                return LedgerView(True, False, False, 'ledger_substituted', [], [], {})
            presented.append((str(row['phrase']), int(row['label_index'])))
    confirmed = []
    used_ids = {}
    confirmed_prefix = parsed['confirmed'][:checkpoint['stores']['confirmed']['length']]
    for record in confirmed_prefix:
        if record.get('kind') == 'genesis':
            continue
        body = record.get('body') if isinstance(record.get('body'), dict) else {}
        approvals = body.get('approvals') if isinstance(body, dict) else None
        if not isinstance(approvals, list):
            return LedgerView(True, False, False, 'ledger_substituted', [], [], {})
        for approval in approvals:
            verdict = verify_approval_document(approval, key['public'], context.dataset_version)
            if verdict['status'] != 'valid':
                return LedgerView(True, False, False, 'ledger_substituted', [], [], {})
            used_ids[verdict['id']] = verdict['payload_hash']
            index = _label_index(verdict['label'], label_names)
            if index is not None:
                confirmed.append((verdict['phrase'], index))
    return LedgerView(True, True, ahead, None, presented, confirmed, used_ids)


def verify_approval_document(approval, public: bytes, dataset_version: str) -> dict:
    """Check one approval object. Does not decide whether a row may train."""
    if not isinstance(approval, dict):
        return {'status': 'forged'}
    phrase = approval.get('phrase')
    label = approval.get('label')
    version = approval.get('dataset_version')
    nonce = approval.get('id')
    signature = approval.get('signature')
    if not all(isinstance(item, str) and item != '' for item in (phrase, label, version, nonce, signature)):
        return {'status': 'forged'}
    try:
        signature_bytes = bytes.fromhex(signature)
    except ValueError:
        return {'status': 'forged'}
    message = confirmation_message(phrase, label, version, nonce)
    if not ed25519.verify(public, message, signature_bytes):
        return {'status': 'forged'}
    if version != dataset_version:
        return {'status': 'reused', 'id': nonce}
    return {
        'status': 'valid',
        'phrase': phrase,
        'label': label,
        'id': nonce,
        'payload_hash': payload_hash(phrase, label, version, nonce),
    }


def classify_approvals(approvals, context: TrustContext, used_ids: dict) -> dict:
    """Verify a batch. Forged or reused proofs reject the batch.

    A missing proof is not forged: the caller simply has no confirmation for
    that row. A signature that verifies only for a different phrase, label,
    version, or nonce does not cover the row it was placed beside.
    """
    key = load_public_key(context)
    if not key['usable']:
        return {
            'batch': 'unavailable',
            'by_row_key': {},
            'reason': 'owner_confirmation_unavailable',
        }
    by_row_key = {}
    seen_ids = dict(used_ids)
    for approval in list(approvals or []):
        verdict = verify_approval_document(approval, key['public'], context.dataset_version)
        if verdict['status'] == 'forged':
            return {'batch': 'forged', 'by_row_key': {}, 'reason': 'forged_confirmation'}
        if verdict['status'] == 'reused':
            return {'batch': 'reused', 'by_row_key': {}, 'reason': 'reused_confirmation'}
        previous = seen_ids.get(verdict['id'])
        if previous is not None and previous != verdict['payload_hash']:
            return {'batch': 'reused', 'by_row_key': {}, 'reason': 'reused_confirmation'}
        seen_ids[verdict['id']] = verdict['payload_hash']
        verdict['approval'] = approval
        by_row_key[(verdict['phrase'], verdict['label'])] = verdict
    return {'batch': 'checked', 'by_row_key': by_row_key, 'reason': None}


def sign_confirmation(private_seed: bytes, *, phrase: str, label: str,
                      dataset_version: str, nonce: str) -> dict:
    """Build one approval. The caller must already hold the private seed.

    Nothing in this function reads ``trusted/`` or an environment variable.
    """
    if not isinstance(private_seed, (bytes, bytearray)) or len(private_seed) != 32:
        raise ConfirmationError('private_key', 'the owner seed must be 32 bytes supplied by the caller')
    signature = ed25519.sign(bytes(private_seed), confirmation_message(
        phrase, label, dataset_version, nonce))
    return {
        'phrase': str(phrase),
        'label': str(label),
        'dataset_version': str(dataset_version),
        'id': str(nonce),
        'signature': signature.hex(),
    }


def sign_rows(private_seed: bytes, rows, label_names, dataset_version: str = DATASET_VERSION) -> list:
    """Sign each ``(phrase, label_index)`` row. Nonces incorporate the content."""
    approvals = []
    for index, (phrase, label) in enumerate(rows):
        name = tuple(label_names)[int(label)]
        nonce = f'v1:{dataset_version}:{name}:{index}:{phrase}'
        approvals.append(sign_confirmation(
            private_seed, phrase=str(phrase), label=name,
            dataset_version=dataset_version, nonce=nonce))
    return approvals


def _refuse_trust_root_write(path: Path) -> None:
    if wi.output_targets_trusted(path) or wi.output_aliases_trusted_file(path):
        raise ConfirmationError(
            'trusted_output_forbidden',
            'the learning code must not write the owner key or the ledger checkpoint')


def _append_line(path: Path, record: dict) -> None:
    _refuse_trust_root_write(path)
    if path.exists() and path.is_symlink():
        raise ConfirmationError('ledger_substituted', 'refusing to append through a symlink')
    path.parent.mkdir(parents=True, exist_ok=True)
    line = json.dumps(record, ensure_ascii=False, sort_keys=True, separators=(',', ':')) + '\n'
    flags = os.O_APPEND | os.O_CREAT | os.O_WRONLY
    fd = os.open(path, flags, 0o644)
    try:
        os.write(fd, line.encode('utf-8'))
        os.fsync(fd)
    finally:
        os.close(fd)


def _append_store(context: TrustContext, store: str, chain_id: str, kind: str, body: dict) -> None:
    path = _store_path(context, store)
    current = _parse_chain(path, chain_id, store)
    if not current['ok']:
        raise ConfirmationError(current['reason'], f'cannot append to a broken {store} chain')
    records = current['records']
    previous = records[-1]['record_hash']
    record = {
        'body': body,
        'chain_id': chain_id,
        'index': len(records),
        'kind': kind,
        'prev_hash': previous,
        'store': store,
    }
    record['record_hash'] = _record_hash(record)
    _append_line(path, record)


def append_decision(context: TrustContext, *, status: str, rows: list, approvals: list,
                    reasons: list, quarantine_reasons: list, caller_provenance) -> None:
    """Append-only. Confirmed rows are written only when ``status`` is accepted.

    Refuses to touch a chain whose checkpoint no longer matches, and refuses
    to write the trust root. Pending lab anchors do not get a package ledger.
    """
    key = load_public_key(context)
    if not key['usable']:
        return
    checkpoint = _load_checkpoint(context, key['public'])
    if not checkpoint['ok']:
        raise ConfirmationError(checkpoint['reason'], 'refusing to append without a valid checkpoint')
    view = inspect_ledger(context)
    if not view.intact:
        raise ConfirmationError(view.reason or 'ledger_integrity', 'refusing to append to a broken ledger')
    chain_id = checkpoint['chain_id']
    named_rows = []
    for (phrase, label), tag in zip(rows, caller_provenance):
        named_rows.append({
            'caller_provenance': None if tag is None else str(tag),
            'label_index': int(label),
            'phrase': str(phrase),
        })
    _append_store(context, 'audit', chain_id, 'audit', {
        'caller_rows': named_rows,
        'quarantine_reasons': list(quarantine_reasons),
        'reasons': list(reasons),
        'status': status,
    })
    payload_rows = []
    for phrase, label in rows:
        payload_rows.append({'label_index': int(label), 'phrase': str(phrase)})
    if status == 'accepted':
        _append_store(context, 'confirmed', chain_id, 'confirmed', {
            'approvals': list(approvals),
            'rows': payload_rows,
        })
    elif status == 'quarantine':
        _append_store(context, 'quarantine', chain_id, 'quarantine', {
            'reasons': list(quarantine_reasons),
            'rows': payload_rows,
        })
    else:
        _append_store(context, 'rejected', chain_id, 'rejected', {
            'reasons': list(reasons),
            'rows': payload_rows,
        })


def _presented_from_audit(records, label_names) -> list:
    presented = []
    for record in records:
        if record.get('kind') == 'genesis':
            continue
        body = record.get('body') if isinstance(record.get('body'), dict) else {}
        for row in body.get('caller_rows') or []:
            if not isinstance(row, dict) or 'phrase' not in row or 'label_index' not in row:
                continue
            presented.append((str(row['phrase']), int(row['label_index'])))
    return presented


def presented_history(context: TrustContext, label_names=('volume', 'timer', 'flashlight')) -> list:
    """Audit presentations, including a suffix past the checkpoint.

    The suffix is not trusted provenance. ``inspect_ledger`` is what decides
    whether the prefix still matches the owner signature.
    """
    key = load_public_key(context)
    if not key['usable']:
        return []
    checkpoint = _load_checkpoint(context, key['public'])
    if not checkpoint['ok']:
        return []
    chain = _parse_chain(_store_path(context, 'audit'), checkpoint['chain_id'], 'audit')
    if not chain['ok']:
        return []
    return _presented_from_audit(chain['records'], label_names)


def sign_checkpoint(context: TrustContext, private_seed: bytes) -> None:
    """Owner step: sign the current chain heads.

    Refuses the lab ``trusted/`` directory and refuses a key file that is not
    marked ``test_only``. The committed anchor stays pending. Tests pass an
    ephemeral seed that never lives in the repository.
    """
    _refuse_trust_root_write(context.checkpoint_path)
    _refuse_trust_root_write(context.key_path)
    key = load_public_key(context)
    if not key['usable'] or not key['test_only']:
        raise ConfirmationError(
            'owner_confirmation_unavailable',
            'checkpoint signing is refused unless the key file is an ephemeral test key')
    expected = ed25519.public_from_seed(private_seed)
    if expected != key['public']:
        raise ConfirmationError('forged_confirmation', 'the seed does not match the public key')
    checkpoint = _load_checkpoint(context, key['public'])
    if not checkpoint['ok']:
        raise ConfirmationError(checkpoint['reason'], 'cannot re-sign an invalid checkpoint')
    stores = {}
    for store in STORES:
        chain = _parse_chain(_store_path(context, store), checkpoint['chain_id'], store)
        if not chain['ok']:
            raise ConfirmationError(chain['reason'], f'cannot sign a broken {store} chain')
        records = chain['records']
        stores[store] = {'head': records[-1]['record_hash'], 'length': len(records)}
    unsigned = {
        'algorithm': 'Ed25519',
        'approval': 'APPROVED',
        'chain_id': checkpoint['chain_id'],
        'dataset_version': context.dataset_version,
        'not_android_ownergate': True,
        'purpose': PURPOSE_CHECKPOINT,
        'schema_version': 1,
        'stores': stores,
    }
    signature = ed25519.sign(bytes(private_seed), _checkpoint_message(unsigned))
    document = dict(unsigned)
    document['signature'] = signature.hex()
    # Publish by replace of a file that is not under trusted/.
    target = wi.prepare_output_path(context.checkpoint_path)
    wi.atomic_write_text(target, json.dumps(document, ensure_ascii=False, indent=2) + '\n')


@dataclass
class TestOwner:
    """Ephemeral owner. The seed stays in this object, not in ``trusted/``."""

    context: TrustContext
    private_seed: bytes

    def sign_rows(self, rows, label_names=('volume', 'timer', 'flashlight')) -> list:
        return sign_rows(self.private_seed, rows, label_names, self.context.dataset_version)

    def resign(self) -> None:
        sign_checkpoint(self.context, self.private_seed)


def create_test_trust(directory: Path, dataset_version: str = DATASET_VERSION) -> TestOwner:
    """Create a keypair and a signed empty ledger inside ``directory``.

    ``directory`` must not be the package ``trusted/`` tree or the package
    ledger. The private seed is returned to the test and written only as
    ``test_owner_seed.hex`` inside that same temporary directory.
    """
    directory = Path(directory).resolve()
    if wi.output_targets_trusted(directory) or directory == DEFAULT_LEDGER_DIR.resolve():
        raise ConfirmationError('trusted_output_forbidden', 'refusing to place a test key in the lab trust root')
    try:
        directory.relative_to(_PACKAGE.resolve())
        inside_package = True
    except ValueError:
        inside_package = False
    if inside_package:
        raise ConfirmationError(
            'trusted_output_forbidden',
            'ephemeral owner keys must be outside the weight lab package')
    directory.mkdir(parents=True, exist_ok=True)
    seed = os.urandom(32)
    public = ed25519.public_from_seed(seed)
    chain_id = os.urandom(16).hex()
    key_path = directory / 'owner_confirmation_key.json'
    checkpoint_path = directory / 'ledger_checkpoint.json'
    ledger_dir = directory / 'ledger'
    ledger_dir.mkdir(parents=True, exist_ok=True)
    key_document = {
        'schema_version': 1,
        'purpose': PURPOSE_KEY,
        'not_android_ownergate': True,
        'approval': 'APPROVED',
        'algorithm': 'Ed25519',
        'public_key_hex': public.hex(),
        'test_only': True,
        'dataset_version': dataset_version,
        'note': (
            'Ephemeral test key generated in a temporary directory. '
            'Not Ivan\'s key. Not Android OwnerGate. Do not copy into trusted/.'
        ),
    }
    key_path.write_text(json.dumps(key_document, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    (directory / 'test_owner_seed.hex').write_text(seed.hex() + '\n', encoding='utf-8')
    context = TrustContext(ledger_dir, key_path, checkpoint_path, dataset_version)
    stores = {}
    for store in STORES:
        record = _genesis(chain_id, store)
        _append_line(_store_path(context, store), record)
        stores[store] = {'head': record['record_hash'], 'length': 1}
    unsigned = {
        'algorithm': 'Ed25519',
        'approval': 'APPROVED',
        'chain_id': chain_id,
        'dataset_version': dataset_version,
        'not_android_ownergate': True,
        'purpose': PURPOSE_CHECKPOINT,
        'schema_version': 1,
        'stores': stores,
    }
    signature = ed25519.sign(seed, _checkpoint_message(unsigned))
    document = dict(unsigned)
    document['signature'] = signature.hex()
    checkpoint_path.write_text(json.dumps(document, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    return TestOwner(context, seed)
