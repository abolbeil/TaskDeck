# Security Policy

TaskDeck follows the vulnerability-disclosure practices of **ISO/IEC 29147** and the handling
process of **ISO/IEC 30111**.

## Supported versions
Only the **latest release** on <https://github.com/abolbeil/TaskDeck/releases> receives security fixes.

## Reporting a vulnerability
Please report privately — **do not open a public issue**:

1. Go to the repository's **Security** tab → **Report a vulnerability** (GitHub private
   vulnerability reporting).
2. Include: affected version, device/Android version, steps to reproduce, impact, and a
   proof of concept if you have one (e.g. a crafted backup file).

Scope: the TaskDeck app (APK and source in this repository). Out of scope: issues requiring a
rooted/compromised device, physical access to an unlocked device, or third-party launchers.

## What to expect
| Step | Target |
|---|---|
| Acknowledgement | within 5 days |
| Triage & severity (CVSS v3.1/v4) | within 14 days |
| Fix released | high/critical: 30 days · others: next release |
| Public advisory (GitHub Security Advisory, credit if wanted) | after the fix is released |

## Handling process (ISO/IEC 30111)
1. **Verify** — reproduce on the latest release.
2. **Assess** — severity, affected versions, workaround.
3. **Remediate** — fix with a regression test; CI (unit, lint, instrumented) must pass.
4. **Release** — signed APK with the same release key; `CHANGELOG.md` entry.
5. **Disclose** — publish an advisory; coordinate timing with the reporter.

## Design notes for researchers
TaskDeck has **no INTERNET permission**, no accounts and no server. The main attack surfaces are
the exported widget receiver (action parameters are validated) and **backup import** (treated as
hostile input — see `SECURITY_PERFORMANCE_AUDIT.md` §10).
