"""Ed25519 sign and verify (RFC 8032). Pure Python, no third-party package.

The Weight Lab uses this only to check owner confirmations. It does not
implement Android OwnerGate, and it does not load a private key by itself.
"""
from __future__ import annotations

import hashlib

_P = 2 ** 255 - 19
_L = 2 ** 252 + 27742317777372353535851937790883648493
_D = (-121665 * pow(121666, _P - 2, _P)) % _P
_I = pow(2, (_P - 1) // 4, _P)
_TWO_D = (2 * _D) % _P


def _sha512(data: bytes) -> bytes:
    return hashlib.sha512(data).digest()


def _recover_x(y: int, sign: int):
    if y >= _P:
        return None
    y2 = (y * y) % _P
    xx = ((y2 - 1) * pow((_D * y2 + 1) % _P, _P - 2, _P)) % _P
    x = pow(xx, (_P + 3) // 8, _P)
    if (x * x - xx) % _P != 0:
        x = (x * _I) % _P
    if (x * x - xx) % _P != 0:
        return None
    if (x & 1) != sign:
        x = (_P - x) % _P
    # RFC 8032: x = 0 with the sign bit set is a non-canonical encoding.
    if x == 0 and sign != 0:
        return None
    return x


def _ed_add(p, q):
    x1, y1, z1, t1 = p
    x2, y2, z2, t2 = q
    a = ((y1 - x1) * (y2 - x2)) % _P
    b = ((y1 + x1) * (y2 + x2)) % _P
    c = (t1 * _TWO_D * t2) % _P
    d = (z1 * 2 * z2) % _P
    e = (b - a) % _P
    f = (d - c) % _P
    g = (d + c) % _P
    h = (b + a) % _P
    return (e * f) % _P, (g * h) % _P, (f * g) % _P, (e * h) % _P


def _ed_double(p):
    x1, y1, z1, _t1 = p
    a = (x1 * x1) % _P
    b = (y1 * y1) % _P
    c = (2 * z1 * z1) % _P
    h = (a + b) % _P
    e = (h - ((x1 + y1) * (x1 + y1)) % _P) % _P
    g = (a - b) % _P
    f = (c + g) % _P
    return (e * f) % _P, (g * h) % _P, (f * g) % _P, (e * h) % _P


def _scalarmult(scalar: int, point):
    result = (0, 1, 1, 0)
    for shift in range(255, -1, -1):
        result = _ed_double(result)
        if (scalar >> shift) & 1:
            result = _ed_add(result, point)
    return result


def _encode_point(point) -> bytes:
    x, y, z, _t = point
    inv_z = pow(z, _P - 2, _P)
    x = (x * inv_z) % _P
    y = (y * inv_z) % _P
    return (y | ((x & 1) << 255)).to_bytes(32, 'little')


def _decode_point(data: bytes):
    if len(data) != 32:
        return None
    raw = int.from_bytes(data, 'little')
    sign = (raw >> 255) & 1
    y = raw & ((1 << 255) - 1)
    x = _recover_x(y, sign)
    if x is None:
        return None
    return x, y, 1, (x * y) % _P


def _is_identity(point) -> bool:
    return _encode_point(point) == (1).to_bytes(32, 'little')


def _has_small_order(point) -> bool:
    """True when the point lies in the cofactor-8 torsion subgroup."""
    return _is_identity(_scalarmult(8, point))


def public_key_ok(public: bytes) -> bool:
    """Reject non-canonical encodings and small-order public keys.

    A small-order public key makes the verification equation hold for a
    signature the attacker can build without the private key.
    """
    if not isinstance(public, (bytes, bytearray)) or len(public) != 32:
        return False
    point = _decode_point(bytes(public))
    if point is None:
        return False
    return not _has_small_order(point)


def _base_point():
    y = (4 * pow(5, _P - 2, _P)) % _P
    x = _recover_x(y, 0)
    if x is None:
        raise RuntimeError('Ed25519 base point does not decode')
    return x, y, 1, (x * y) % _P


_B = _base_point()


def _secret_expand(seed: bytes) -> tuple:
    if len(seed) != 32:
        raise ValueError('Ed25519 private seed must be 32 bytes')
    digest = _sha512(seed)
    scalar = bytearray(digest[:32])
    scalar[0] &= 248
    scalar[31] &= 63
    scalar[31] |= 64
    return int.from_bytes(scalar, 'little'), digest[32:]


def public_from_seed(seed: bytes) -> bytes:
    """Return the 32-byte public key for a 32-byte seed. The seed is not stored."""
    scalar, _prefix = _secret_expand(seed)
    return _encode_point(_scalarmult(scalar, _B))


def sign(seed: bytes, message: bytes) -> bytes:
    """RFC 8032 signature. ``seed`` is the 32-byte private key."""
    if not isinstance(message, (bytes, bytearray)):
        raise TypeError('message must be bytes')
    scalar, prefix = _secret_expand(seed)
    public = _encode_point(_scalarmult(scalar, _B))
    nonce = int.from_bytes(_sha512(prefix + bytes(message)), 'little') % _L
    commitment = _encode_point(_scalarmult(nonce, _B))
    challenge = int.from_bytes(_sha512(commitment + public + bytes(message)), 'little') % _L
    signature_scalar = (nonce + challenge * scalar) % _L
    return commitment + signature_scalar.to_bytes(32, 'little')


def verify(public: bytes, message: bytes, signature: bytes) -> bool:
    """Return True when ``signature`` is valid for ``message`` under ``public``."""
    if len(public) != 32 or len(signature) != 64:
        return False
    if not isinstance(message, (bytes, bytearray)):
        return False
    if not public_key_ok(public):
        return False
    point_r = _decode_point(signature[:32])
    point_a = _decode_point(public)
    if point_r is None or point_a is None or _has_small_order(point_r):
        return False
    signature_scalar = int.from_bytes(signature[32:], 'little')
    if signature_scalar >= _L:
        return False
    challenge = int.from_bytes(
        _sha512(signature[:32] + public + bytes(message)), 'little') % _L
    left = _scalarmult(signature_scalar, _B)
    right = _ed_add(point_r, _scalarmult(challenge, point_a))
    return _encode_point(left) == _encode_point(right)
