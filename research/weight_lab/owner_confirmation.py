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

What a valid checkpoint guarantees, together with the weight binding: the
checkpointed prefix is the history the owner signed, the sequence is the one
recorded in the binding, and new weights are authorized only when that
checkpoint names their SHA-256. Deletion, truncation below that prefix,
substitution, or restoring an older signed checkpoint while the binding still
names the newer one all fail closed. An unsigned tail is not acceptance.
Cutting it back to the signed length does not authorize another update.

What a consistent rollback still restores, with no external anchor: the older
``ledger_checkpoint.json``, the older ``weight_binding.json``, and a ledger
truncated to that pair (including ``checkpoint_history.jsonl``). The public
key file and the weight file are not required for the gate to treat that pair
as intact. There is no monotonic counter outside those files. Tracked files
under ``trusted/`` make the checkpoint and the binding a git diff. The ledger
directory is gitignored. ``external_anchor_status`` stays disabled: the owner
chooses an anchor, and this process does not implement one. Pending approval
means the anchor is off, not that a Cursor Agent key stands in for Ivan. No
private key is generated for the committed files.

One file cannot lower trust. If the binding or the checkpoint is no longer
pending (a signature, a sequence above 0, or a non-zero hash is present), or
if ``checkpoint_history`` records an activation, a missing, pending, or
unreadable key is a load refusal (``trust_downgrade``), not a skip. Deleting
or corrupting the binding or the checkpoint while that history still shows an
activation is the same refusal. An unreadable history file next to a
still-pending binding does not by itself fail the lab path.

The same refusal applies when an audit, confirmed, quarantine, or rejected
chain still contains a checkpoint or activation event and the binding, the
checkpoint, or the history is missing or pending. If the ``ledger/`` directory
exists and any of the four store files is a real chain, all four must be
intact hash chains with one shared ``chain_id``. A missing, empty, or broken
chain is ``trust_downgrade``, not a skipped file. A non-genesis record in
``confirmed``, ``quarantine``, or ``rejected`` must cite the ``record_hash``
of a non-genesis audit line (``audit_record_hash``). An audit file that is
only the genesis line, while those stores still have records, is a rollback.
Deleting ``ledger/`` entirely, or replacing all four chains with one intact
older copy, is still the same class as the three-file rollback above. It is
not detected here. Bytes that never parse as a chain (the historical lab
markers, or a history file with no chain files) are not that evidence and
stay on the pending lab path.

Each history line stores the signed checkpoint. Inspection requires those
signatures and a continuous ``prev_checkpoint_hash`` chain. Deleting one of
two checkpoints that share a parent, then repairing the unsigned
``record_hash`` chain, leaves a continuous signed chain. That erasure is the
same class as the three-file rollback above.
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
PURPOSE_BINDING = 'weight_lab_weight_binding_only'
STORES = ('audit', 'confirmed', 'quarantine', 'rejected')
GENESIS_PREV = '0' * 64
EMPTY_HASH = '0' * 64
_DECISION_STATUSES = ('genesis', 'audit', 'activation')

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
    binding_path: Path | None = None

    def __post_init__(self):
        object.__setattr__(self, 'ledger_dir', Path(self.ledger_dir))
        object.__setattr__(self, 'key_path', Path(self.key_path))
        object.__setattr__(self, 'checkpoint_path', Path(self.checkpoint_path))
        binding = self.binding_path
        if binding is None:
            binding = Path(self.checkpoint_path).with_name('weight_binding.json')
        object.__setattr__(self, 'binding_path', Path(binding))


def default_trust() -> TrustContext:
    """The lab anchor, from this file's directory. Pending until Ivan approves a key.

    Paths are derived from ``__file__`` on each call. Rebinding the module
    globals does not point the main path at another directory.
    """
    root = Path(__file__).resolve().parent
    return TrustContext(
        root / 'ledger',
        root / 'trusted' / 'owner_confirmation_key.json',
        root / 'trusted' / 'ledger_checkpoint.json',
        DATASET_VERSION,
        root / 'trusted' / 'weight_binding.json',
    )


def key_fingerprint(public: bytes) -> str:
    return hashlib.sha256(bytes(public)).hexdigest()


def external_anchor_status() -> dict:
    """The external monotonic anchor is not implemented.

    The owner chooses one (protected git, a personal counter, or an
    append-only log this process cannot write). Nothing here contacts it.
    Local files are not that anchor. The lab path stays off until the owner
    installs a key.
    """
    return {
        'enabled': False,
        'implemented': False,
        'reason': 'external_anchor_disabled',
        'choice': 'owner',
    }


def checkpoint_digest(document: dict) -> str:
    """SHA-256 of the canonical checkpoint, signature included."""
    return hashlib.sha256(canonical_json_bytes(document)).hexdigest()


def _inside_package(path: Path) -> bool:
    try:
        Path(path).resolve().relative_to(_PACKAGE.resolve())
    except ValueError:
        return False
    return True


def trust_inside_package(context: TrustContext) -> bool:
    return any(_inside_package(path) for path in (
        context.ledger_dir, context.key_path, context.checkpoint_path, context.binding_path))


def _same_context(left: TrustContext, right: TrustContext) -> bool:
    return all(
        Path(getattr(left, name)).resolve() == Path(getattr(right, name)).resolve()
        for name in ('ledger_dir', 'key_path', 'checkpoint_path', 'binding_path')
    ) and left.dataset_version == right.dataset_version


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
    if len(public) != 32 or not ed25519.public_key_ok(public):
        result['reason'] = 'small_order_public_key'
        result['public'] = b''
        return result
    result['usable'] = True
    result['reason'] = None
    result['public'] = public
    return result


def _checkpoint_message(unsigned: dict) -> bytes:
    return canonical_json_bytes(unsigned)


def _owned_hash(value) -> bool:
    """A 64-hex digest that is not the all-zero placeholder."""
    if not isinstance(value, str) or len(value) != 64 or value.lower() == EMPTY_HASH:
        return False
    return all(character in '0123456789abcdefABCDEF' for character in value)


def _nonempty_signature(document: dict) -> bool:
    signature = document.get('signature')
    return isinstance(signature, str) and signature.strip() != ''


def _sequence_above_zero(document: dict) -> bool:
    sequence = document.get('sequence')
    return isinstance(sequence, int) and not isinstance(sequence, bool) and sequence > 0


def binding_claims_active(document) -> bool:
    """True when the binding file is no longer the pending lab placeholder."""
    if not isinstance(document, dict):
        return False
    if document.get('approval') == 'APPROVED' or _nonempty_signature(document) or _sequence_above_zero(document):
        return True
    return _owned_hash(document.get('weights_sha256')) or _owned_hash(document.get('checkpoint_hash'))


def checkpoint_claims_active(document) -> bool:
    """True when the checkpoint file is no longer the pending lab placeholder."""
    if not isinstance(document, dict):
        return False
    if document.get('approval') == 'APPROVED' or _nonempty_signature(document) or _sequence_above_zero(document):
        return True
    return _owned_hash(document.get('weights_sha256')) or _owned_hash(document.get('prev_checkpoint_hash'))


def _load_checkpoint(context: TrustContext, public: bytes) -> dict:
    document = _read_json(Path(context.checkpoint_path))
    if document is None:
        return {'ok': False, 'reason': 'checkpoint_missing'}
    return _interpret_checkpoint(document, public, context.dataset_version)


def _interpret_checkpoint(document: dict, public: bytes, dataset_version: str) -> dict:
    if not isinstance(document, dict):
        return {'ok': False, 'reason': 'checkpoint_invalid'}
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
    if document.get('dataset_version') != dataset_version:
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    if document.get('schema_version') != 2:
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    sequence = document.get('sequence')
    previous = document.get('prev_checkpoint_hash')
    weights_hash = document.get('weights_sha256')
    decision_status = document.get('decision_status')
    if not isinstance(sequence, int) or sequence < 0 or isinstance(sequence, bool):
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    if previous != EMPTY_HASH and (not isinstance(previous, str) or len(previous) != 64):
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    if sequence == 0 and previous != EMPTY_HASH:
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    if not isinstance(weights_hash, str) or len(weights_hash) != 64:
        return {'ok': False, 'reason': 'checkpoint_invalid'}
    if decision_status not in _DECISION_STATUSES:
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
        'sequence': sequence,
        'prev_checkpoint_hash': previous,
        'weights_sha256': weights_hash,
        'decision_status': decision_status,
        'hash': checkpoint_digest(document),
        'document': document,
    }


def _load_binding(context: TrustContext, public: bytes) -> dict:
    document = _read_json(Path(context.binding_path))
    if document is None:
        return {'ok': False, 'reason': 'binding_missing'}
    if (document.get('purpose') != PURPOSE_BINDING
            or document.get('not_android_ownergate') is not True
            or document.get('approval') != 'APPROVED'
            or document.get('algorithm') != 'Ed25519'
            or document.get('schema_version') != 2):
        return {'ok': False, 'reason': 'checkpoint_rollback'}
    signature = document.get('signature')
    if not isinstance(signature, str):
        return {'ok': False, 'reason': 'checkpoint_rollback'}
    unsigned = {key: value for key, value in document.items() if key != 'signature'}
    try:
        signature_bytes = bytes.fromhex(signature)
    except ValueError:
        return {'ok': False, 'reason': 'checkpoint_rollback'}
    if not ed25519.verify(public, canonical_json_bytes(unsigned), signature_bytes):
        return {'ok': False, 'reason': 'checkpoint_rollback'}
    sequence = document.get('sequence')
    checkpoint_hash = document.get('checkpoint_hash')
    weights_hash = document.get('weights_sha256')
    if (not isinstance(sequence, int) or sequence < 0 or isinstance(sequence, bool)
            or not isinstance(checkpoint_hash, str) or len(checkpoint_hash) != 64
            or not isinstance(weights_hash, str) or len(weights_hash) != 64):
        return {'ok': False, 'reason': 'checkpoint_rollback'}
    return {
        'ok': True,
        'reason': None,
        'sequence': sequence,
        'checkpoint_hash': checkpoint_hash,
        'weights_sha256': weights_hash,
        'test_only': document.get('test_only') is True,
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


def _history_path(context: TrustContext) -> Path:
    return Path(context.ledger_dir) / 'checkpoint_history.jsonl'


def _parse_history_file(path: Path) -> dict:
    """Append-only checkpoint hashes. A repeated sequence is a fork."""
    if not path.is_file():
        return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
    records = []
    seen = set()
    try:
        text = path.read_text(encoding='utf-8')
    except (OSError, UnicodeError):
        return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
    if text == '':
        return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
    for line_number, line in enumerate(text.splitlines(), start=1):
        if not line.strip():
            return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
        try:
            item = json.loads(line)
        except json.JSONDecodeError:
            return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
        if not isinstance(item, dict) or 'record_hash' not in item:
            return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
        claimed = item['record_hash']
        unsigned = {key: value for key, value in item.items() if key != 'record_hash'}
        if _record_hash(unsigned) != claimed:
            return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
        expected_prev = GENESIS_PREV if line_number == 1 else records[-1]['record_hash']
        if item.get('prev_hash') != expected_prev:
            return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
        sequence = item.get('sequence')
        if not isinstance(sequence, int) or isinstance(sequence, bool) or sequence < 0:
            return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
        if sequence in seen:
            return {'ok': False, 'reason': 'checkpoint_fork', 'records': records}
        seen.add(sequence)
        for field in ('checkpoint_hash', 'prev_checkpoint_hash', 'weights_sha256'):
            value = item.get(field)
            if not isinstance(value, str) or len(value) != 64:
                return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
        records.append(item)
    if not records:
        return {'ok': False, 'reason': 'checkpoint_history', 'records': []}
    return {'ok': True, 'reason': None, 'records': records}


def _append_history(context: TrustContext, *, sequence: int, checkpoint_hash: str,
                    prev_checkpoint_hash: str, weights_sha256: str, decision_status: str,
                    checkpoint_document: dict, dir_fd: int | None = None) -> None:
    path = _history_path(context)
    previous = GENESIS_PREV
    if path.is_file() and path.stat().st_size:
        parsed = _parse_history_file(path)
        if not parsed['ok']:
            raise ConfirmationError(parsed['reason'], 'refusing to extend a broken checkpoint history')
        if any(record['sequence'] == sequence for record in parsed['records']):
            raise ConfirmationError('checkpoint_fork', 'this sequence is already in the checkpoint history')
        previous = parsed['records'][-1]['record_hash']
    record = {
        'checkpoint': checkpoint_document,
        'checkpoint_hash': checkpoint_hash,
        'decision_status': decision_status,
        'prev_checkpoint_hash': prev_checkpoint_hash,
        'prev_hash': previous,
        'sequence': sequence,
        'weights_sha256': weights_sha256,
    }
    record['record_hash'] = _record_hash(record)
    _append_line(path, record, dir_fd=dir_fd)


def _record_is_checkpoint_event(item) -> bool:
    if not isinstance(item, dict):
        return False
    if item.get('kind') == 'checkpoint':
        return True
    body = item.get('body')
    if not isinstance(body, dict):
        return False
    if body.get('status') == 'checkpoint':
        return True
    return body.get('decision_status') in ('activation', 'audit')


def _store_file_state(path: Path, store: str) -> dict:
    """Classify one chain file: missing, inert, empty, valid, or broken.

    Inert means the bytes never parse as a record with ``record_hash``. The
    historical lab markers are inert. An empty file, a hash mismatch, or a
    line that claims to be a record and is not are broken.
    """
    if path.is_symlink():
        return {'state': 'broken', 'reason': 'ledger_substituted'}
    if not path.exists():
        return {'state': 'missing'}
    try:
        text = path.read_text(encoding='utf-8')
    except (OSError, UnicodeError):
        return {'state': 'broken', 'reason': 'ledger_substituted'}
    if text == '':
        return {'state': 'empty', 'reason': 'ledger_deleted'}
    parsed = []
    saw_record = False
    for line in text.splitlines():
        if not line.strip():
            return {'state': 'broken', 'reason': 'ledger_substituted'}
        try:
            item = json.loads(line)
        except json.JSONDecodeError:
            parsed.append(None)
            continue
        if isinstance(item, dict) and isinstance(item.get('record_hash'), str):
            saw_record = True
        parsed.append(item)
    if not saw_record:
        return {'state': 'inert'}
    records = []
    chain_id = None
    for line_number, item in enumerate(parsed, start=1):
        if not isinstance(item, dict) or 'record_hash' not in item:
            return {'state': 'broken', 'reason': 'ledger_substituted'}
        claimed = item['record_hash']
        unsigned = {key: value for key, value in item.items() if key != 'record_hash'}
        if _record_hash(unsigned) != claimed:
            return {'state': 'broken', 'reason': 'ledger_substituted'}
        if line_number == 1:
            chain_id = item.get('chain_id')
            if not isinstance(chain_id, str) or chain_id == '':
                return {'state': 'broken', 'reason': 'ledger_substituted'}
            if item.get('kind') != 'genesis':
                return {'state': 'broken', 'reason': 'ledger_substituted'}
        if item.get('chain_id') != chain_id or item.get('store') != store:
            return {'state': 'broken', 'reason': 'ledger_substituted'}
        if item.get('index') != line_number - 1:
            return {'state': 'broken', 'reason': 'ledger_substituted'}
        expected_prev = GENESIS_PREV if line_number == 1 else records[-1]['record_hash']
        if item.get('prev_hash') != expected_prev:
            return {'state': 'broken', 'reason': 'ledger_substituted'}
        records.append(item)
    return {'state': 'valid', 'reason': None, 'chain_id': chain_id, 'records': records}


def _data_chains_cite_audit(states: dict) -> bool:
    """Every non-genesis data record must name a non-genesis audit hash."""
    audit_hashes = {
        record['record_hash']
        for record in states['audit']['records']
        if record.get('kind') != 'genesis'
    }
    for store in ('confirmed', 'quarantine', 'rejected'):
        for record in states[store]['records']:
            if record.get('kind') == 'genesis':
                continue
            body = record.get('body')
            cited = body.get('audit_record_hash') if isinstance(body, dict) else None
            if cited not in audit_hashes:
                return False
    return True


def ledger_directory_report(context: TrustContext) -> dict:
    """``absent``, ``inert``, ``intact``, or ``downgrade``.

    ``absent`` is a missing directory: the same class as deleting ``ledger/``.
    ``inert`` is a directory whose four store files are missing or are not
    chains at all. ``intact`` is four valid chains, one ``chain_id``, and
    data records that cite audit. Anything else is ``downgrade``.
    ``past_genesis`` is true only for an intact ledger that has moved past
    the genesis line.
    """
    ledger = Path(context.ledger_dir)
    empty = {'status': 'absent', 'past_genesis': False}
    if ledger.is_symlink():
        return {'status': 'downgrade', 'past_genesis': False}
    if not ledger.exists():
        return empty
    if not ledger.is_dir():
        return {'status': 'downgrade', 'past_genesis': False}
    states = {
        store: _store_file_state(ledger / f'{store}.jsonl', store)
        for store in STORES
    }
    kinds = [states[store]['state'] for store in STORES]
    if all(kind in ('missing', 'inert') for kind in kinds):
        return {'status': 'inert', 'past_genesis': False}
    if all(kind == 'valid' for kind in kinds):
        chain_ids = {states[store]['chain_id'] for store in STORES}
        if len(chain_ids) == 1 and _data_chains_cite_audit(states):
            past = any(
                record.get('kind') != 'genesis'
                for store in STORES
                for record in states[store]['records']
            )
            return {'status': 'intact', 'past_genesis': past}
    return {'status': 'downgrade', 'past_genesis': False}


def ledger_has_checkpoint_events(context: TrustContext) -> bool:
    """True when a chain file still contains a checkpoint or activation event.

    A missing ledger directory is false. Garbage that does not parse as such
    an event is false. Genesis-only chains are false. The load path does not
    treat that false as permission to skip a broken sibling chain: see
    ``ledger_directory_report``.
    """
    ledger = Path(context.ledger_dir)
    if not ledger.is_dir():
        return False
    for store in STORES:
        path = ledger / f'{store}.jsonl'
        if not path.is_file():
            continue
        try:
            text = path.read_text(encoding='utf-8')
        except (OSError, UnicodeError):
            continue
        for line in text.splitlines():
            if not line.strip():
                continue
            try:
                item = json.loads(line)
            except json.JSONDecodeError:
                continue
            if _record_is_checkpoint_event(item):
                return True
    return False


def checkpoint_history_activity(context: TrustContext) -> str:
    """``absent``, ``inactive`` (genesis only), ``active``, or ``broken``.

    ``active`` means an activation, a sequence above 0, or a visible fork.
    An unreadable file is ``broken`` and is not, by itself, an activation.
    """
    path = _history_path(context)
    if not path.is_file():
        return 'absent'
    parsed = _parse_history_file(path)
    for record in parsed['records']:
        if record.get('decision_status') == 'activation':
            return 'active'
        sequence = record.get('sequence')
        if isinstance(sequence, int) and not isinstance(sequence, bool) and sequence > 0:
            return 'active'
    if not parsed['ok']:
        if parsed['reason'] == 'checkpoint_fork':
            return 'active'
        return 'broken'
    return 'inactive'


def _event_bodies(records) -> list:
    bodies = []
    for record in records:
        body = record.get('body') if isinstance(record.get('body'), dict) else {}
        if body.get('status') != 'checkpoint':
            continue
        sequence = body.get('sequence')
        if not isinstance(sequence, int) or isinstance(sequence, bool):
            continue
        bodies.append(body)
    return bodies


def _event_block(records, checkpoint: dict) -> str | None:
    """A later or duplicated signature in the audit chain blocks the file."""
    seen = set()
    for body in _event_bodies(records):
        sequence = body['sequence']
        if sequence in seen:
            return 'checkpoint_fork'
        seen.add(sequence)
        if sequence > checkpoint['sequence']:
            return 'activation_replay'
    return None


def _signed_prev_reason(records, public: bytes, checkpoint: dict, dataset_version: str) -> str | None:
    """Each history line must be a signed checkpoint, linked by prev_checkpoint_hash."""
    previous_hash = EMPTY_HASH
    previous_sequence = -1
    for index, record in enumerate(records):
        checked = _interpret_checkpoint(record.get('checkpoint'), public, dataset_version)
        if not checked['ok']:
            return 'checkpoint_history'
        if (checked['hash'] != record.get('checkpoint_hash')
                or checked['sequence'] != record.get('sequence')
                or checked['prev_checkpoint_hash'] != record.get('prev_checkpoint_hash')
                or checked['weights_sha256'] != record.get('weights_sha256')
                or checked['decision_status'] != record.get('decision_status')):
            return 'checkpoint_history'
        if checked['prev_checkpoint_hash'] != previous_hash:
            return 'checkpoint_rollback'
        if index == 0:
            if checked['sequence'] != 0 or checked['prev_checkpoint_hash'] != EMPTY_HASH:
                return 'checkpoint_history'
        elif checked['sequence'] != previous_sequence + 1:
            return 'checkpoint_rollback'
        previous_hash = checked['hash']
        previous_sequence = checked['sequence']
    if previous_hash != checkpoint['hash']:
        return 'checkpoint_rollback'
    return None


def _history_reason(context: TrustContext, checkpoint: dict, public: bytes) -> str | None:
    parsed = _parse_history_file(_history_path(context))
    if not parsed['ok']:
        return parsed['reason']
    last = parsed['records'][-1]
    if (last['checkpoint_hash'] != checkpoint['hash']
            or last['sequence'] != checkpoint['sequence']
            or last['weights_sha256'] != checkpoint['weights_sha256']
            or last['prev_checkpoint_hash'] != checkpoint['prev_checkpoint_hash']):
        return 'checkpoint_rollback'
    return _signed_prev_reason(parsed['records'], public, checkpoint, context.dataset_version)


def _signed_proposal_digest_ok(records, checkpoint: dict) -> bool:
    length = checkpoint['stores']['audit']['length']
    proposals = []
    for record in records[:length]:
        body = record.get('body') if isinstance(record.get('body'), dict) else {}
        if body.get('status') == 'awaiting_owner_activation':
            proposals.append(body)
    if not proposals:
        return False
    return proposals[-1].get('weight_digest') == checkpoint['weights_sha256']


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
    binding = _load_binding(context, key['public'])
    if not binding['ok']:
        return LedgerView(True, False, False, binding['reason'], [], [], {})
    if (binding['checkpoint_hash'] != checkpoint['hash']
            or binding['sequence'] != checkpoint['sequence']
            or binding['weights_sha256'] != checkpoint['weights_sha256']
            or binding['test_only'] != key['test_only']):
        return LedgerView(True, False, False, 'checkpoint_rollback', [], [], {})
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
    block = _event_block(parsed['audit'], checkpoint)
    if block:
        return LedgerView(True, False, False, block, [], [], {})
    history = _history_reason(context, checkpoint, key['public'])
    if history:
        return LedgerView(True, False, False, history, [], [], {})
    if (checkpoint['decision_status'] == 'activation'
            and not _signed_proposal_digest_ok(parsed['audit'], checkpoint)):
        return LedgerView(True, False, False, 'activation_mismatch', [], [], {})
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


def _install_file_at(dir_fd: int, name: str, payload: bytes, mode: int) -> None:
    """Create ``name`` in an already-opened directory and replace that entry.

    The directory descriptor is the only path. ``O_NOFOLLOW`` refuses a
    symlink planted under that directory. The temporary name is removed if
    the replace fails.
    """
    if name in ('', '.', '..') or '/' in name or '\\' in name:
        raise ConfirmationError('ledger_substituted', 'refusing a path separator in a directory write')
    temporary = f'.{name}.{os.urandom(8).hex()}.tmp'
    flags = os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW
    try:
        fd = os.open(temporary, flags, mode, dir_fd=dir_fd)
    except OSError as exc:
        raise ConfirmationError('ledger_substituted', f'cannot create {name}: {exc}') from exc
    try:
        os.fchmod(fd, mode)
        view = payload
        while view:
            written = os.write(fd, view)
            if written <= 0:
                raise ConfirmationError('ledger_substituted', f'cannot write {name}')
            view = view[written:]
        os.fsync(fd)
    except OSError as exc:
        raise ConfirmationError('ledger_substituted', f'cannot write {name}: {exc}') from exc
    finally:
        os.close(fd)
    try:
        os.replace(temporary, name, src_dir_fd=dir_fd, dst_dir_fd=dir_fd)
    except OSError as exc:
        try:
            os.unlink(temporary, dir_fd=dir_fd)
        except OSError:
            pass
        raise ConfirmationError('ledger_substituted', f'cannot replace {name}: {exc}') from exc


def _append_line(path: Path, record: dict, dir_fd: int | None = None) -> None:
    _refuse_trust_root_write(path)
    line = json.dumps(record, ensure_ascii=False, sort_keys=True, separators=(',', ':')) + '\n'
    payload = line.encode('utf-8')
    if dir_fd is None:
        if path.exists() and path.is_symlink():
            raise ConfirmationError('ledger_substituted', 'refusing to append through a symlink')
        path.parent.mkdir(parents=True, exist_ok=True)
        flags = os.O_APPEND | os.O_CREAT | os.O_WRONLY
        fd = os.open(path, flags, 0o644)
    else:
        flags = os.O_APPEND | os.O_CREAT | os.O_WRONLY | os.O_NOFOLLOW
        try:
            fd = os.open(path.name, flags, 0o644, dir_fd=dir_fd)
        except OSError as exc:
            raise ConfirmationError('ledger_substituted', f'refusing to append {path.name}: {exc}') from exc
    try:
        os.write(fd, payload)
        os.fsync(fd)
    finally:
        os.close(fd)


def _append_store(context: TrustContext, store: str, chain_id: str, kind: str, body: dict,
                  dir_fd: int | None = None) -> str:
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
    _append_line(path, record, dir_fd=dir_fd)
    return record['record_hash']


def append_decision(context: TrustContext, *, status: str, rows: list, approvals: list,
                    reasons: list, quarantine_reasons: list, caller_provenance,
                    weight_digest: str | None = None, gate: dict | None = None) -> None:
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
    metrics = dict(gate or {})
    audit_record_hash = _append_store(context, 'audit', chain_id, 'audit', {
        'caller_rows': named_rows,
        'checkpoint_hash': checkpoint['hash'],
        'checkpoint_sequence': checkpoint['sequence'],
        'gate': metrics,
        'quarantine_reasons': list(quarantine_reasons),
        'reasons': list(reasons),
        'status': status,
        'weight_digest': weight_digest,
    })
    payload_rows = []
    for phrase, label in rows:
        payload_rows.append({'label_index': int(label), 'phrase': str(phrase)})
    if status in ('accepted', 'awaiting_owner_activation'):
        _append_store(context, 'confirmed', chain_id, 'confirmed', {
            'approvals': list(approvals),
            'audit_record_hash': audit_record_hash,
            'gate': metrics,
            'rows': payload_rows,
            'weight_digest': weight_digest,
        })
    elif status == 'quarantine':
        _append_store(context, 'quarantine', chain_id, 'quarantine', {
            'audit_record_hash': audit_record_hash,
            'reasons': list(quarantine_reasons),
            'rows': payload_rows,
        })
    else:
        _append_store(context, 'rejected', chain_id, 'rejected', {
            'audit_record_hash': audit_record_hash,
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


def _closed_trust(reason: str, origin: str, context: TrustContext | None, key: dict | None = None) -> dict:
    public = b'' if key is None else key.get('public') or b''
    return {
        'ok': False,
        'blocked': True,
        'context': context,
        'reason': reason,
        'usable': False,
        'test_only': bool(key and key.get('test_only')),
        'fingerprint': key_fingerprint(public) if public else None,
        'trust_origin': origin,
        'public': public,
    }


def rejection_for_main_key(key: dict) -> str | None:
    """Why a loaded key must not drive the package path. None means it may."""
    if key.get('reason') == 'small_order_public_key':
        return 'small_order_public_key'
    if key.get('test_only'):
        return 'test_key_rejected'
    return None


def open_trust(trust: TrustContext | None, test_mode: bool = False) -> dict:
    """Main path reads only the package anchor. Test mode is explicit.

    A ``test_only`` key is never admitted on the main path, including one
    placed in ``trusted/``. An arbitrary ``trust=`` argument is not the main
    path. Test mode refuses the package ledger and the package ``trusted/``
    tree, and it never authorizes writing active package weights.
    """
    package = default_trust()
    if not test_mode:
        if trust is not None and not _same_context(trust, package):
            return _closed_trust('foreign_trust', 'rejected', trust)
        key = load_public_key(package)
        rejected = rejection_for_main_key(key)
        if rejected:
            return _closed_trust(rejected, 'rejected', package, key)
        return {
            'ok': True,
            'blocked': False,
            'context': package,
            'reason': None if key['usable'] else key['reason'],
            'usable': key['usable'],
            'test_only': False,
            'fingerprint': key_fingerprint(key['public']) if key['public'] else None,
            'trust_origin': 'owner' if key['usable'] else 'unavailable',
            'public': key['public'],
        }
    if trust is None or trust_inside_package(trust):
        return _closed_trust('test_trust_rejected', 'rejected', trust)
    key = load_public_key(trust)
    if key['reason'] == 'small_order_public_key':
        return _closed_trust('small_order_public_key', 'rejected', trust, key)
    if not key['usable'] or not key['test_only']:
        return _closed_trust('test_key_required', 'rejected', trust, key)
    return {
        'ok': True,
        'blocked': False,
        'context': trust,
        'reason': None,
        'usable': True,
        'test_only': True,
        'fingerprint': key_fingerprint(key['public']),
        'trust_origin': 'test',
        'public': key['public'],
    }


def _proposal_tail(context: TrustContext, checkpoint: dict) -> dict:
    """The unsigned suffix must be exactly one proposal, on audit and confirmed."""
    latest = None
    for store in STORES:
        chain = _parse_chain(_store_path(context, store), checkpoint['chain_id'], store)
        if not chain['ok']:
            raise ConfirmationError(chain['reason'], f'cannot read the {store} chain')
        extra = len(chain['records']) - checkpoint['stores'][store]['length']
        if store in ('audit', 'confirmed'):
            if extra != 1:
                raise ConfirmationError(
                    'activation_refused',
                    'activation signs exactly one uncommitted proposal')
            if store == 'audit':
                latest = chain['records'][-1]
        elif extra != 0:
            raise ConfirmationError(
                'activation_refused',
                'a rejected or quarantined tail is not an activation')
    body = latest.get('body') if isinstance(latest, dict) else None
    if not isinstance(body, dict) or body.get('status') != 'awaiting_owner_activation':
        raise ConfirmationError(
            'activation_refused',
            'the latest decision did not pass the gate as a proposal')
    return body


def advance_checkpoint(context: TrustContext, private_seed: bytes, *,
                       weights_sha256: str | None, decision_status: str,
                       allow_owner_key: bool = False) -> dict:
    """Sign the next checkpoint. Sequence increases by one.

    ``audit`` keeps the current weight hash and only anchors the ledger tail.
    ``activation`` binds a new weight hash and is refused unless the tail is
    one proposal the gate marked ``awaiting_owner_activation``. Learning code
    passes ``allow_owner_key=False`` and can sign only an ephemeral test key.
    The owner tool is what passes ``allow_owner_key=True``, and even then this
    function refuses a path inside the package.
    """
    if decision_status not in ('audit', 'activation'):
        raise ConfirmationError('checkpoint_invalid', 'unknown checkpoint decision')
    _refuse_trust_root_write(context.checkpoint_path)
    _refuse_trust_root_write(context.binding_path)
    _refuse_trust_root_write(context.key_path)
    if trust_inside_package(context):
        raise ConfirmationError(
            'trusted_output_forbidden',
            'checkpoint signing does not write the package trust root')
    key = load_public_key(context)
    if not key['usable']:
        raise ConfirmationError(
            key['reason'] or 'owner_confirmation_unavailable',
            'refusing to sign without a usable public key')
    if key['test_only']:
        if allow_owner_key:
            raise ConfirmationError('test_key_rejected', 'an owner signature cannot use a test key')
    elif not allow_owner_key:
        raise ConfirmationError(
            'owner_tool_required',
            'a non-test key is signed only by the offline owner tool')
    if not isinstance(private_seed, (bytes, bytearray)) or len(private_seed) != 32:
        raise ConfirmationError('private_key', 'the owner seed must be 32 bytes supplied by the caller')
    if ed25519.public_from_seed(bytes(private_seed)) != key['public']:
        raise ConfirmationError('forged_confirmation', 'the seed does not match the public key')
    checkpoint = _load_checkpoint(context, key['public'])
    if not checkpoint['ok']:
        raise ConfirmationError(checkpoint['reason'], 'cannot sign an invalid checkpoint')
    view = inspect_ledger(context)
    if not view.intact:
        raise ConfirmationError(view.reason or 'ledger_integrity', 'refusing to sign a broken anchor')
    if not view.ahead:
        raise ConfirmationError('checkpoint_current', 'there is no uncommitted decision to sign')
    proposal_digest = None
    if decision_status == 'activation':
        body = _proposal_tail(context, checkpoint)
        proposal_digest = body.get('weight_digest')
        if (not isinstance(proposal_digest, str) or proposal_digest != weights_sha256
                or not isinstance(weights_sha256, str) or len(weights_sha256) != 64
                or weights_sha256 == EMPTY_HASH):
            raise ConfirmationError(
                'activation_refused',
                'activation requires the proposal weight_digest, not another candidate')
        bound_hash = weights_sha256
    else:
        bound_hash = checkpoint['weights_sha256']
    _append_store(context, 'audit', checkpoint['chain_id'], 'checkpoint', {
        'decision_status': decision_status,
        'prev_checkpoint_hash': checkpoint['hash'],
        'proposal_weight_digest': proposal_digest,
        'sequence': checkpoint['sequence'] + 1,
        'status': 'checkpoint',
        'weights_sha256': bound_hash,
    })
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
        'decision_status': decision_status,
        'not_android_ownergate': True,
        'prev_checkpoint_hash': checkpoint['hash'],
        'purpose': PURPOSE_CHECKPOINT,
        'schema_version': 2,
        'sequence': checkpoint['sequence'] + 1,
        'stores': stores,
        'weights_sha256': bound_hash,
    }
    signature = ed25519.sign(bytes(private_seed), _checkpoint_message(unsigned))
    document = dict(unsigned)
    document['signature'] = signature.hex()
    target = wi.prepare_output_path(context.checkpoint_path)
    wi.atomic_write_text(target, json.dumps(document, ensure_ascii=False, indent=2) + '\n')
    _write_binding(context, bytes(private_seed), document, key)
    _append_history(
        context,
        sequence=unsigned['sequence'],
        checkpoint_hash=checkpoint_digest(document),
        prev_checkpoint_hash=unsigned['prev_checkpoint_hash'],
        weights_sha256=bound_hash,
        decision_status=decision_status,
        checkpoint_document=document,
    )
    return {
        'sandbox_accepted': decision_status == 'activation',
        'accepted': False,
        'promoted': False,
        'writes_active_weights': False,
        'sequence': unsigned['sequence'],
        'weights_sha256': bound_hash,
        'checkpoint_hash': checkpoint_digest(document),
        'prev_checkpoint_hash': unsigned['prev_checkpoint_hash'],
        'key_fingerprint': key_fingerprint(key['public']),
        'test_only': key['test_only'],
        'trust_origin': 'test' if key['test_only'] else 'owner',
        'decision_status': decision_status,
    }


def _write_binding(context: TrustContext, private_seed: bytes, checkpoint_document: dict, key: dict,
                   dir_fd: int | None = None) -> None:
    unsigned = {
        'algorithm': 'Ed25519',
        'approval': 'APPROVED',
        'checkpoint_hash': checkpoint_digest(checkpoint_document),
        'key_fingerprint': key_fingerprint(key['public']),
        'not_android_ownergate': True,
        'purpose': PURPOSE_BINDING,
        'schema_version': 2,
        'sequence': checkpoint_document['sequence'],
        'test_only': key['test_only'] is True,
        'weights_sha256': checkpoint_document['weights_sha256'],
    }
    signature = ed25519.sign(bytes(private_seed), canonical_json_bytes(unsigned))
    document = dict(unsigned)
    document['signature'] = signature.hex()
    text = json.dumps(document, ensure_ascii=False, indent=2) + '\n'
    if dir_fd is None:
        target = wi.prepare_output_path(context.binding_path)
        wi.atomic_write_text(target, text)
    else:
        _install_file_at(dir_fd, Path(context.binding_path).name, text.encode('utf-8'), 0o644)


def commit_audit(context: TrustContext, private_seed: bytes) -> dict:
    """Anchor the current tail without authorizing new weights."""
    return advance_checkpoint(
        context, private_seed, weights_sha256=None, decision_status='audit', allow_owner_key=False)


def activate_weights(context: TrustContext, private_seed: bytes, weights_sha256: str) -> dict:
    """Test-key activation. Does not write package weights or the package ledger."""
    return advance_checkpoint(
        context, private_seed, weights_sha256=weights_sha256,
        decision_status='activation', allow_owner_key=False)


def sign_checkpoint(context: TrustContext, private_seed: bytes) -> dict:
    """Test helper: commit the tail. Refuses the lab trust root and non-test keys."""
    return commit_audit(context, private_seed)


@dataclass
class TestOwner:
    """Ephemeral owner. The seed stays in this object, not in ``trusted/``."""

    context: TrustContext
    private_seed: bytes

    def sign_rows(self, rows, label_names=('volume', 'timer', 'flashlight')) -> list:
        return sign_rows(self.private_seed, rows, label_names, self.context.dataset_version)

    def resign(self) -> dict:
        """Commit the unsigned tail. Does not authorize new weights."""
        return commit_audit(self.context, self.private_seed)

    def activate(self, weights_sha256: str) -> dict:
        """Sign one proposal and bind its weight hash. Test key only."""
        return activate_weights(self.context, self.private_seed, weights_sha256)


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
        'decision_status': 'genesis',
        'not_android_ownergate': True,
        'prev_checkpoint_hash': EMPTY_HASH,
        'purpose': PURPOSE_CHECKPOINT,
        'schema_version': 2,
        'sequence': 0,
        'stores': stores,
        'weights_sha256': EMPTY_HASH,
    }
    signature = ed25519.sign(seed, _checkpoint_message(unsigned))
    document = dict(unsigned)
    document['signature'] = signature.hex()
    checkpoint_path.write_text(json.dumps(document, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    key_info = load_public_key(context)
    _write_binding(context, seed, document, key_info)
    _append_history(
        context,
        sequence=0,
        checkpoint_hash=checkpoint_digest(document),
        prev_checkpoint_hash=EMPTY_HASH,
        weights_sha256=EMPTY_HASH,
        decision_status='genesis',
        checkpoint_document=document,
    )
    return TestOwner(context, seed)
