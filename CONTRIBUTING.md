# Contributing to DRISS

DRISS is maintained on spare time: issues and pull requests are read, but answers may take a
while.

## Issues and pull requests

- **Small fixes** (a bug, a typo, a translation): a pull request is welcome directly.
- **Anything else** (a feature, a change of behaviour, a refactoring): **open an issue first**,
  so that we agree on it before you spend time on the code. What is already planned:
  [`ROADMAP.md`](ROADMAP.md).
- **A security problem**: not in a public issue, see [`SECURITY.md`](SECURITY.md).
- **The keyboard** (keys, layouts, the popup of variants) is Funcboard, a repository of its own:
  [boolgasoft/funcboard-android-keyboard-library](https://github.com/boolgasoft/funcboard-android-keyboard-library).

## Before a pull request

- Build and check as described in [`BUILD.md`](BUILD.md): `./gradlew buildAll` must pass
  (compilation, tests, lint).
- Say in the pull request what you tried it on: the phone and its Android version, the
  server's system and desktop.

## Code

- **Everything in the code is in English**: comments, identifiers, log messages, interface
  texts.
- Follow the style of the code around: fields start with `m` (`mKeyboard`), local variables
  with `l` (`lColors`).
- **Interface texts come in the three languages of DRISS**: English, French and Arabic, in the
  app (`sources/client/app/src/main/res/values*/strings.xml`) and in the server
  (`sources/server/src/main/resources/i18n/texts*.properties`). If you cannot write one of
  them, say so in the pull request.
- Arabic is written right to left: a new screen must still read correctly that way.

## Changing the version

The version, displayed and exchanged at connection, is **`release.build.protocolMin.protocolMax`**
(`2.1.6.6`). A release is tagged and published as `<release>.<build>`, without a "v" (`2.1`).

It is set in **one place**, `gradle.properties` at the root (`driss.release`, `driss.build`,
`driss.protocolMin`, `driss.protocolMax`), read by the app (through its build) and the server
(through a class generated at build time). It changes **only for a new public release**, when
the maintainer decides: not for a test, not for a fix in progress. A pull request leaves it as
it is.

Rules:

- **The release never goes back to zero**, even when the protocol changes: release then build
  tell which version is the newest.
- **A new protocol** (a command added or changed): raise `protocolMax`. `protocolMin` only rises
  when an old protocol is dropped; a peer left below it can no longer connect (the message says
  the server or the app is too old).
- **Never change the format of the handshake** (`AuthenticationCommand`,
  `AuthenticationCommandResponse`): it is the only message read before knowing which protocol
  the other side speaks.
- On Android, the `versionCode` is computed (`release × 1000 + build`): it must grow, or
  installing over the previous version is refused.
- The protocol is one module, `:protocol`, shared by the app and the server: nothing to copy
  from one to the other.
