# Security policy

## Reporting a vulnerability

Please **do not open a public issue**. Use GitHub's private reporting instead: the
**Security** tab of this repository, then **Report a vulnerability**. Only the maintainer sees
the report.

The DRISS server types and moves the mouse on the computer it runs on: anything that lets
someone else drive it, crash it or read what is typed is worth reporting.

## Supported versions

Only the latest release is supported: fixes go into the next one.

## Known limitations, not vulnerabilities

These are documented in [Security](docs/security.md) and
[Troubleshooting](docs/troubleshooting.md), and are not bugs:

- on Windows and Linux, the computer's key and the list of paired devices are **common to every
  account** of the computer: any local account can read the key and change the list;
- Android 6 to 9 connect through TLS 1.2 (restricted to its strong settings), having no TLS 1.3;
- Windows does not let simulated input reach its secure desktop (UAC prompt, lock screen), nor
  windows running as administrator unless the server does too.
