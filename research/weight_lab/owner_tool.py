"""Offline tool for the weight-lab owner.

Training code must not import this module. It does not talk to Android
OwnerGate. It does not write a private key inside the git repository, and it
does not write the package ``trusted/`` directory. Ivan copies a public key
and a checkpoint in by hand, in a commit he reviews.

Run ``python owner_tool.py --help`` from ``research/weight_lab``.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

import ed25519
import owner_confirmation as confirm


def _repo_root() -> Path | None:
    here = Path(__file__).resolve()
    for parent in here.parents:
        if (parent / '.git').exists():
            return parent
    return None


def _require_outside_repo(path: Path, what: str) -> Path:
    """Refuse a private-key or working-copy path inside the git checkout."""
    resolved = Path(path).expanduser().resolve()
    root = _repo_root()
    if root is not None:
        try:
            resolved.relative_to(root)
        except ValueError:
            return resolved
        raise SystemExit(f'{what} must be outside the git repository: {resolved}')
    if confirm._inside_package(resolved):
        raise SystemExit(f'{what} must be outside the weight lab package: {resolved}')
    return resolved


def _read_seed(path: Path) -> bytes:
    resolved = _require_outside_repo(path, 'the private key file')
    text = resolved.read_text(encoding='utf-8').strip()
    try:
        seed = bytes.fromhex(text)
    except ValueError as exc:
        raise SystemExit('the private key file is not 32 hex-encoded bytes') from exc
    if len(seed) != 32:
        raise SystemExit('the private key file is not 32 bytes')
    return seed


def _floor_path(seed_path: Path) -> Path:
    """The floor file beside the seed. A symlink is followed, then refused inside the tree."""
    resolved = _require_outside_repo(seed_path, 'the private key file')
    destination = resolved.parent / 'owner_signed_sequence.json'
    real = Path(os.path.realpath(destination))
    return _require_outside_repo(real, 'owner_signed_sequence.json')


def assert_owner_sequence(seed_path: Path, sequence: int) -> None:
    """Refuse sequence <= the last one this key already signed.

    The record sits beside the private key, outside the repository. It is the
    owner's local note, not an external anchor. Deleting it removes the note.
    """
    path = _floor_path(seed_path)
    if not path.is_file():
        return
    try:
        data = json.loads(path.read_text(encoding='utf-8'))
    except (OSError, UnicodeError, json.JSONDecodeError) as exc:
        raise SystemExit(f'локальная запись sequence не читается: {exc}') from exc
    last = data.get('last_sequence')
    if isinstance(last, int) and not isinstance(last, bool) and sequence <= last:
        raise SystemExit(
            f'отказ: sequence {sequence} не больше уже подписанной {last}. '
            'Локальная запись владельца не даёт подписать этот откат.')


def record_owner_sequence(seed_path: Path, sequence: int, checkpoint_hash: str) -> None:
    path = _floor_path(seed_path)
    path.write_text(json.dumps({
        'last_sequence': sequence,
        'last_checkpoint_hash': checkpoint_hash,
        'note': 'Local owner floor beside the private key. Not an external anchor. Not in the repository.',
    }, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    os.chmod(path, 0o600)


def _print_signed(title: str, payload: dict) -> None:
    canonical = confirm.canonical_json_bytes(payload).decode('utf-8')
    print(title)
    print(canonical)


def command_keygen(args: argparse.Namespace) -> int:
    directory = _require_outside_repo(args.out, 'the key directory')
    directory.mkdir(parents=True, exist_ok=True)
    seed_path = directory / 'owner_seed.hex'
    if seed_path.exists():
        raise SystemExit(f'refusing to overwrite {seed_path}')
    seed = os.urandom(32)
    public = ed25519.public_from_seed(seed)
    seed_path.write_text(seed.hex() + '\n', encoding='utf-8')
    os.chmod(seed_path, 0o600)
    document = {
        'schema_version': 1,
        'purpose': confirm.PURPOSE_KEY,
        'not_android_ownergate': True,
        'approval': 'PENDING_OWNER_APPROVAL',
        'algorithm': 'Ed25519',
        'public_key_hex': public.hex(),
        'test_only': False,
        'note': (
            'Public key only. Ivan sets approval to APPROVED in a reviewed commit '
            'after checking this hex. This is not Android OwnerGate.'
        ),
    }
    (directory / 'owner_public_key.json').write_text(
        json.dumps(document, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    _print_signed('Публичный ключ (в репозиторий копирует только владелец):', document)
    print(f'Закрытый ключ записан вне репозитория: {seed_path}')
    return 0


def command_sign_row(args: argparse.Namespace) -> int:
    seed = _read_seed(args.seed)
    approval = confirm.sign_confirmation(
        seed, phrase=args.phrase, label=args.label,
        dataset_version=args.dataset_version, nonce=args.id)
    message = {
        'dataset_version': args.dataset_version,
        'id': args.id,
        'label': args.label,
        'phrase': args.phrase,
    }
    _print_signed('Подписывается канонический JSON строки:', message)
    _print_signed('Объект подтверждения:', approval)
    return 0


def _trust_from_dir(directory: Path) -> confirm.TrustContext:
    resolved = _require_outside_repo(directory, 'the working directory')
    return confirm.TrustContext(
        resolved / 'ledger',
        resolved / 'owner_confirmation_key.json',
        resolved / 'ledger_checkpoint.json',
        confirm.DATASET_VERSION,
        resolved / 'weight_binding.json',
    )


def command_sign_genesis(args: argparse.Namespace) -> int:
    assert_owner_sequence(Path(args.seed), 0)
    seed = _read_seed(args.seed)
    directory = _require_outside_repo(args.out, 'the genesis directory')
    if directory.exists() and any(directory.iterdir()):
        raise SystemExit(f'refusing to write genesis into a non-empty directory: {directory}')
    public = ed25519.public_from_seed(seed)
    directory.mkdir(parents=True)
    chain_id = os.urandom(16).hex()
    key_document = {
        'schema_version': 1,
        'purpose': confirm.PURPOSE_KEY,
        'not_android_ownergate': True,
        'approval': 'APPROVED',
        'algorithm': 'Ed25519',
        'public_key_hex': public.hex(),
        'test_only': False,
        'dataset_version': confirm.DATASET_VERSION,
    }
    context = _trust_from_dir(directory)
    context.key_path.write_text(
        json.dumps(key_document, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    context.ledger_dir.mkdir(parents=True)
    stores = {}
    for store in confirm.STORES:
        record = confirm._genesis(chain_id, store)
        confirm._append_line(confirm._store_path(context, store), record)
        stores[store] = {'head': record['record_hash'], 'length': 1}
    unsigned = {
        'algorithm': 'Ed25519',
        'approval': 'APPROVED',
        'chain_id': chain_id,
        'dataset_version': confirm.DATASET_VERSION,
        'decision_status': 'genesis',
        'not_android_ownergate': True,
        'prev_checkpoint_hash': confirm.EMPTY_HASH,
        'purpose': confirm.PURPOSE_CHECKPOINT,
        'schema_version': 2,
        'sequence': 0,
        'stores': stores,
        'weights_sha256': confirm.EMPTY_HASH,
    }
    _print_signed('Подписывается генезис контрольной точки:', unsigned)
    signature = ed25519.sign(seed, confirm.canonical_json_bytes(unsigned))
    document = dict(unsigned)
    document['signature'] = signature.hex()
    context.checkpoint_path.write_text(
        json.dumps(document, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    key = confirm.load_public_key(context)
    confirm._write_binding(context, seed, document, key)
    confirm._append_history(
        context,
        sequence=0,
        checkpoint_hash=confirm.checkpoint_digest(document),
        prev_checkpoint_hash=confirm.EMPTY_HASH,
        weights_sha256=confirm.EMPTY_HASH,
        decision_status='genesis',
        checkpoint_document=document,
    )
    record_owner_sequence(Path(args.seed), 0, confirm.checkpoint_digest(document))
    print(f'Рабочая копия генезиса (не каталог пакета): {directory}')
    return 0


def command_sign_activation(args: argparse.Namespace) -> int:
    seed = _read_seed(args.seed)
    context = _trust_from_dir(args.work)
    checkpoint = confirm._load_checkpoint(context, ed25519.public_from_seed(seed))
    if not checkpoint['ok']:
        raise SystemExit(f'контрольная точка не проверяется: {checkpoint["reason"]}')
    view = confirm.inspect_ledger(context)
    if not view.intact or not view.ahead:
        raise SystemExit('нет неподписанного предложения для активации')
    body = confirm._proposal_tail(context, checkpoint)
    _print_signed('Последнее решение шлюза (фразы и метки берёт владелец из журнала):', body)
    print(f'weight_digest предложения: {body.get("weight_digest")}')
    print('Метрики гейта (до подписи):')
    print(json.dumps(body.get('gate') or {}, ensure_ascii=False, sort_keys=True))
    print(f'Текущая sequence: {checkpoint["sequence"]}')
    print(f'Хэш текущей точки: {checkpoint["hash"]}')
    print(f'SHA-256 весов, которые будут привязаны: {args.weights_sha256}')
    if args.weights_sha256 != body.get('weight_digest'):
        raise SystemExit('хэш активации не совпадает с weight_digest предложения')
    assert_owner_sequence(Path(args.seed), checkpoint['sequence'] + 1)
    grant = confirm.advance_checkpoint(
        context, seed, weights_sha256=args.weights_sha256,
        decision_status='activation', allow_owner_key=True)
    print(
        f'Подписана активация sequence={grant["sequence"]} '
        f'prev={grant["prev_checkpoint_hash"]} '
        f'checkpoint={grant["checkpoint_hash"]}'
    )
    print('Файлы лежат в рабочей копии. В trusted/ их переносит только владелец.')
    record_owner_sequence(Path(args.seed), grant['sequence'], grant['checkpoint_hash'])
    return 0


def command_sign_audit(args: argparse.Namespace) -> int:
    seed = _read_seed(args.seed)
    context = _trust_from_dir(args.work)
    checkpoint = confirm._load_checkpoint(context, ed25519.public_from_seed(seed))
    if not checkpoint['ok']:
        raise SystemExit(f'контрольная точка не проверяется: {checkpoint["reason"]}')
    print(f'Якорь журнала без смены весов. sequence сейчас {checkpoint["sequence"]}.')
    print(f'Хэш весов остаётся {checkpoint["weights_sha256"]}.')
    assert_owner_sequence(Path(args.seed), checkpoint['sequence'] + 1)
    grant = confirm.advance_checkpoint(
        context, seed, weights_sha256=None, decision_status='audit', allow_owner_key=True)
    print(f'Подписан якорь sequence={grant["sequence"]} checkpoint={grant["checkpoint_hash"]}')
    record_owner_sequence(Path(args.seed), grant['sequence'], grant['checkpoint_hash'])
    return 0


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description='Offline owner signatures for the weight lab.')
    commands = parser.add_subparsers(dest='command', required=True)
    keygen = commands.add_parser('keygen', help='create a key pair outside the repository')
    keygen.add_argument('--out', required=True)
    keygen.set_defaults(func=command_keygen)
    row = commands.add_parser('sign-row', help='sign one phrase and label')
    row.add_argument('--seed', required=True)
    row.add_argument('--phrase', required=True)
    row.add_argument('--label', required=True)
    row.add_argument('--id', required=True)
    row.add_argument('--dataset-version', default=confirm.DATASET_VERSION)
    row.set_defaults(func=command_sign_row)
    genesis = commands.add_parser('sign-genesis', help='sign an empty ledger outside the repository')
    genesis.add_argument('--seed', required=True)
    genesis.add_argument('--out', required=True)
    genesis.set_defaults(func=command_sign_genesis)
    activation = commands.add_parser('sign-activation', help='sign one proposal and a weight hash')
    activation.add_argument('--seed', required=True)
    activation.add_argument('--work', required=True)
    activation.add_argument('--weights-sha256', required=True)
    activation.set_defaults(func=command_sign_activation)
    audit = commands.add_parser('sign-audit', help='anchor the ledger without new weights')
    audit.add_argument('--seed', required=True)
    audit.add_argument('--work', required=True)
    audit.set_defaults(func=command_sign_audit)
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return int(args.func(args))


if __name__ == '__main__':
    sys.exit(main())
