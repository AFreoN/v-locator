# Security policy

V Locator handles people's locations, so security reports are taken seriously.

## Reporting a vulnerability

Please **don't open a public issue**. Report it privately through GitHub:
**Security → Report a vulnerability** on
[github.com/AFreoN/v-locator](https://github.com/AFreoN/v-locator/security/advisories/new).

Include what you found, how to reproduce it, and what an attacker could do with it. Expect a reply
within a couple of weeks. This is a personal project with no bug bounty.

## In scope

- The protocol in `protocol/`: pairing, key derivation, encryption, replay protection and message
  parsing.
- Anything that lets someone get a location without the owner's consent, or without a
  notification appearing.
- Accepting messages that are forged, replayed or tampered with.
- Key handling at rest (`KeyVault`), and app data leaking through backups, logs or exported
  components.

## Known limitations (not vulnerabilities)

These are listed in the README under *What it doesn't protect*:

- The carrier can see SMS metadata.
- There's no forward secrecy.
- Someone holding the unlocked phone can pair it.
- The app depends on Google Play services for location and QR scanning.
