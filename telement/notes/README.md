# Implementation notes

How to build each parity entry on Element X Android: the Element X and matrix-rust-sdk code involved, the SDK's gaps,
and the research behind them. These are the "Mobile notes" the
[parity specification](https://git.hloth.dev/telement/telement-desktop/src/branch/main/parity/README.md) carried until
2026-12-20, copied from Desktop commit 95784fac2a when the specification dropped them.

- Each area file (`foundations.md`, `chat-list.md` and so on) holds the notes of its entries under their `TL-` IDs.
  `research.md` and `porting-guide.md` are the specification's files as of that commit.
- The parity specification stays the source of truth for behavior, data formats and product decisions. These notes say
  how Android gets there.
- Bullets about iOS stay for a future iOS port.
- Undecided ideas and recommendations here are not rules. Later owner decisions, in
  [TELEMENT.md's decision log](../../TELEMENT.md#decision-log) and in the parity specification, win.
- Links point to the specification on git.hloth.dev, which has changed since; its `research.md` is the copy here.
