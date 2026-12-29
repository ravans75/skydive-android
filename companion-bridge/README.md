# Skydive ↔ Antigravity CLI Companion Bridge

Pairs **Skydive for Android** with your computer's official, unmodified **Antigravity CLI (`agy`)** without ever extracting or reusing Antigravity OAuth tokens.

## Why This Exists
Under **Section 6** of Google Antigravity's Terms, third-party apps cannot extract Antigravity OAuth tokens or turn Antigravity into a raw model proxy — **but invoking the unmodified `agy` CLI (`agy -p --output-format json`) where `agy` manages its own login is permitted for local personal scripting.**

## Quick Start

1. Make sure `agy` is installed and signed in on your computer:
   ```bash
   agy --version
   ```
2. Start the companion bridge (zero external dependencies — Python 3.9+ stdlib only):
   ```bash
   python3 companion-bridge/skydive_agy_bridge.py --host 127.0.0.1 --port 8787
   ```
3. *(Recommended for Android release APKs, which enforce HTTPS)* Expose it securely over HTTPS using Tailscale Serve:
   ```bash
   tailscale serve https / http://127.0.0.1:8787
   ```
4. In **Skydive for Android**, open **Account & Brain → Antigravity CLI Bridge**, paste the **Bridge URL** and **Pairing Token** printed in your terminal, and tap **Test & Connect**.
