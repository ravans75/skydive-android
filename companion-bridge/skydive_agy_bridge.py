#!/usr/bin/env python3
"""
Skydive Android <-> Official Antigravity CLI (`agy`) Companion Bridge.

Section 6 Compliant:
- Invokes the unmodified official `agy` binary in headless JSON mode (`agy -p --output-format json`).
- `agy` manages its own Google login locally; this script NEVER reads or extracts OAuth tokens.
- Protected by a random pairing Bearer token printed at startup.

Usage:
  python3 skydive_agy_bridge.py --host 0.0.0.0 --port 8787
  # Optional fixed token:
  SKYDIVE_BRIDGE_TOKEN="your-secret" python3 skydive_agy_bridge.py

For remote access over HTTPS (recommended for Android release builds), expose via
Tailscale Serve (`tailscale serve https / http://127.0.0.1:8787`) or Cloudflare Tunnel.
"""

import argparse
import base64
import hmac
import json
import os
import secrets
import shutil
import subprocess
import tempfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Optional


def detect_agy_version(agy_bin: str) -> str:
    try:
        out = subprocess.run(
            [agy_bin, "--version"],
            capture_output=True,
            text=True,
            timeout=5,
            check=False,
        )
        return (out.stdout or out.stderr or "").strip().splitlines()[0][:64]
    except Exception:
        return "unknown"


def make_handler(agy_bin: str, pairing_token: str, agy_version: str, timeout_sec: int):
    class BridgeHandler(BaseHTTPRequestHandler):
        def log_message(self, fmt: str, *args) -> None:
            print(f"[skydive-bridge] {self.address_string()} - {fmt % args}", flush=True)

        def _send_json(self, status: int, payload: dict) -> None:
            data = json.dumps(payload).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def _authorized(self) -> bool:
            auth = self.headers.get("Authorization", "")
            expected = f"Bearer {pairing_token}"
            return hmac.compare_digest(auth, expected)

        def do_GET(self) -> None:
            if self.path.rstrip("/") == "/health":
                if not self._authorized():
                    self._send_json(401, {"error": "Invalid pairing token"})
                    return
                self._send_json(
                    200,
                    {
                        "ok": True,
                        "bridge": "skydive-agy-bridge",
                        "agy_version": agy_version,
                    },
                )
                return
            self._send_json(404, {"error": "Not found"})

        def do_POST(self) -> None:
            if self.path.rstrip("/") != "/v1/plan":
                self._send_json(404, {"error": "Not found"})
                return
            if not self._authorized():
                self._send_json(401, {"error": "Invalid pairing token"})
                return

            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(length) if length > 0 else b"{}"
            try:
                req = json.loads(raw.decode("utf-8"))
            except json.JSONDecodeError:
                self._send_json(400, {"error": "Invalid JSON body"})
                return

            system_prompt = req.get("system_prompt", "")
            user_prompt = req.get("user_prompt", "")
            screenshot_b64: Optional[str] = req.get("screenshot_base64")

            temp_img_path: Optional[str] = None
            try:
                prompt_parts = [system_prompt.strip(), "\n---\n", user_prompt.strip()]
                if screenshot_b64:
                    fd, temp_img_path = tempfile.mkstemp(prefix="skydive_screen_", suffix=".jpg")
                    with os.fdopen(fd, "wb") as f:
                        f.write(base64.b64decode(screenshot_b64))
                    prompt_parts.append(f"\n\nCurrent screen image file: {temp_img_path}")

                full_prompt = "\n".join(p for p in prompt_parts if p)

                cmd = [agy_bin, "-p", full_prompt, "--output-format", "json"]
                proc = subprocess.run(
                    cmd,
                    capture_output=True,
                    text=True,
                    timeout=timeout_sec,
                    check=False,
                )

                if proc.returncode != 0:
                    err = (proc.stderr or proc.stdout or f"agy exited with {proc.returncode}").strip()
                    self._send_json(502, {"error": err[:400]})
                    return

                stdout = proc.stdout.strip()
                # Extract the model's final text field if wrapped in agy's JSON envelope
                result_text = stdout
                try:
                    env = json.loads(stdout)
                    if isinstance(env, dict):
                        for key in ("result", "response", "text", "output"):
                            val = env.get(key)
                            if isinstance(val, str) and val.strip():
                                result_text = val.strip()
                                break
                except json.JSONDecodeError:
                    pass

                self._send_json(200, {"result": result_text})
            except subprocess.TimeoutExpired:
                self._send_json(504, {"error": f"agy timed out after {timeout_sec}s"})
            except Exception as exc:
                self._send_json(500, {"error": str(exc)})
            finally:
                if temp_img_path and os.path.exists(temp_img_path):
                    try:
                        os.remove(temp_img_path)
                    except OSError:
                        pass

    return BridgeHandler


def main() -> None:
    parser = argparse.ArgumentParser(description="Skydive Android <-> Antigravity CLI Companion Bridge")
    parser.add_argument("--host", default="127.0.0.1", help="Bind host (default: 127.0.0.1)")
    parser.add_argument("--port", type=int, default=8787, help="Bind port (default: 8787)")
    parser.add_argument("--agy", default="agy", help="Path to official agy CLI binary")
    parser.add_argument("--timeout", type=int, default=60, help="Per-step agy timeout in seconds")
    args = parser.parse_args()

    agy_bin = shutil.which(args.agy) or args.agy
    if not shutil.which(agy_bin) and not os.path.isfile(agy_bin):
        raise SystemExit(
            f"Could not find official '{args.agy}' binary on PATH. "
            "Install Antigravity CLI and sign in with `agy` first."
        )

    token = os.environ.get("SKYDIVE_BRIDGE_TOKEN") or secrets.token_urlsafe(24)
    version = detect_agy_version(agy_bin)

    server = ThreadingHTTPServer(
        (args.host, args.port),
        make_handler(agy_bin, token, version, args.timeout),
    )

    print("=" * 60)
    print("  Skydive <-> Antigravity CLI Companion Bridge")
    print("=" * 60)
    print(f"  agy binary    : {agy_bin} ({version})")
    print(f"  Listening on  : http://{args.host}:{args.port}")
    print(f"  Pairing Token : {token}")
    print("-" * 60)
    print("  Enter the Bridge URL & Pairing Token in Skydive Android:")
    print("  Sign-In / Brain Switcher -> Antigravity CLI Bridge")
    print("  Tip: Expose over HTTPS with `tailscale serve` for release APKs.")
    print("=" * 60, flush=True)

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down bridge.")
        server.server_close()


if __name__ == "__main__":
    main()
