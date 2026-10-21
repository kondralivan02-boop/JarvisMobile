# Jarvis Weight Lab — Grok handoff (isolated)
Branch: `experiment/grok-weight-lab-handoff-20261021`
Path: `research/weight_lab/`
No Android integration; no production code edits; no GitHub Actions.

## Files
- `experiment.py`: original isolated learning algorithm (comments shortened for transfer).
- `continual_learning.py`: sequential learning with replay and rollback.
- `safe_inference.py`, `test_safe_inference.py`: fail-closed prototype inference gate and tests.

The original binary `.npz` files are **not uploaded to GitHub**. Generate new weights locally from the actual source; verify independently. They are not pretrained weights.

## Reproduce
From `research/weight_lab` with Python 3 and NumPy:
```sh
python experiment.py
python continual_learning.py
python -m unittest -v test_safe_inference.py
```
The first two scripts generate `weights.npz` and `continual_weights.npz` in the same directory.

## Reference observations, NOT guaranteed outcomes
In ChatGPT's isolated Python environment on 2026-10-21:
- First experiment: 2/6 -> 6/6.
- Continual: old 6/6 -> 6/6; new 0/4 -> 4/4.
- Five unittest cases passed.
These observations require independent reproduction by Grok. Tiny toy data is not evidence of autonomous learning or robust safety.

## Existing local artifact SHA-256 (not GitHub artifacts)
- weights.npz: `8d6842971eba010adf67a3339efc541c5feb45748bbf36ea75f3511fb5e6770f`
- continual_weights.npz: `1b420b3ebc02b45b1ef8481938da22062d852a1fdfc54247b8845b8151062f95`
NPZ archive byte hashes can vary due to archive metadata; compare numerical arrays and schema, not only binary file hash.

## Boundaries
- Keep experiments isolated; no production Jarvis, OwnerGate, CELL, or device integration.
- No automatic execution of candidate intents.
- Independently test conflicting commands, malformed weights, and out-of-distribution inputs.
- Report actual branch/SHA, tests, artifacts, and limitations in Issue #33.
