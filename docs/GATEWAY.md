# Gateway Setup Guide (`gateway/noise_gw.py`)

`gateway/noise_gw.py` is a lightweight Python 3 server designed to run on a Raspberry Pi or any Linux VPS. It bridges your J2ME handset (`NokiaChat`, `NokiaNet`, `NokiaSSH`) over an encrypted **Noise_IK_25519_ChaChaPoly** TCP tunnel to modern services.

---

## 1. Requirements

- **Linux / Raspberry Pi** (ARM64 or x86_64) with Python 3.9+
- **Python package:** `cryptography` (or `pynacl` — standard on Debian/Ubuntu via `sudo apt install python3-cryptography`)
- **Optional media tools:** `ffmpeg` and `Pillow` (`python3-pil`) for image downscaling and audio/video transcoding (`AMR/MP3/3GP`)
- **Optional offline voice-to-text:** `faster-whisper` + `numpy` inside `~/nokia_gw/stt_venv` (for voice prompts in AI chat)

---

## 2. Initial Setup & Key Generation

```bash
mkdir -p ~/nokia_gw/stt
cp gateway/noise_gw.py ~/nokia_gw/
cp gateway/stt_whisper.py ~/nokia_gw/stt/

# Generate the gateway's static X25519 keypair (~/.nokia_gw/server.key)
python3 ~/nokia_gw/noise_gw.py init
```

Note the 64-character hex **server public key** printed by `init` (or `python3 ~/nokia_gw/noise_gw.py key`). Paste it into `spravochnik/src/sprav/GwUi.java` (`SERVER_PUB`) along with your server's `IP:22022` (`DEFAULT_ADDR`), then rebuild your MIDlets.

---

## 3. Running as a Systemd Service

Edit `gateway/nokia-gw.service.example` with your username/paths and install it:

```bash
sudo cp gateway/nokia-gw.service.example /etc/systemd/system/nokia-gw.service
sudo systemctl daemon-reload
sudo systemctl enable --now nokia-gw.service
systemctl status nokia-gw.service
```

Make sure TCP port `22022` (or your chosen port) is forwarded / open in your firewall.

---

## 4. Enrolling a Phone

Each MIDlet (`NokiaChat`, `NokiaNet`, `NokiaSSH`) generates its own static X25519 key inside its private RMS storage.

1. On the server, generate a 10-minute one-time 8-digit enrollment code:
   ```bash
   python3 ~/nokia_gw/noise_gw.py enroll
   ```
2. On the phone, open the app -> **Create phone key** -> **Enroll by code** -> enter the 8 digits.
3. The phone's public key is automatically appended to `~/.nokia_gw/clients.txt`.

> **Multi-gateway failover:** In the phone's `Gateway address` field, you can list multiple comma-separated gateways (`primary.example:22022, backup.example:22022`). If they share the same `server.key` and have your phone's public key in `clients.txt`, the client automatically fails over between them.

---

## 5. Enabling Telegram Bot Bridge (Optional)

1. Create a bot via `@BotFather` and copy the bot token.
2. Save it to `~/.nokia_gw/tg_bot.conf` (`chmod 600`):
   ```text
   token YOUR_BOT_TOKEN_HERE
   ```
3. Restart `nokia-gw.service`. Message your bot from Telegram; approve your own chat ID inside `NokiaChat` (unapproved senders are quarantined in "Strangers").

---

## 6. Enabling AI Chat & Offline Whisper Voice Prompts (Optional)

1. Copy `gateway/agy.conf.example` to `~/.nokia_gw/agy.conf` (`chmod 600`) and configure `mode mock`, `mode cli`, or `mode http`:
   - `mode mock`: safe offline test backend (supports `/help`, `/status`, `/diag`, `/code`).
   - `mode cli`: runs any CLI command (`cmd your-cli -p {prompt}`), optionally routing traffic + DNS through a SOCKS5h/HTTP proxy (`proxy socks5h://127.0.0.1:1080`).
   - `mode http`: sends JSON `{prompt, history}` to a local HTTP endpoint.
2. To enable **voice prompts from the phone's microphone** (Nokia AMR -> WAV -> offline speech recognition):
   ```bash
   sudo apt install -y ffmpeg python3-venv
   python3 -m venv ~/nokia_gw/stt_venv
   ~/nokia_gw/stt_venv/bin/pip install --upgrade pip
   ~/nokia_gw/stt_venv/bin/pip install faster-whisper numpy
   ```
   `stt_whisper.py` loads 16 kHz mono WAV via Python stdlib `wave` + `numpy` (avoiding PyAV compatibility issues on Python 3.13) and runs `faster-whisper` (`base`, `int8`) completely offline.

---

## 7. Security Notes

- Never commit `~/.nokia_gw/` (`server.key`, `clients.txt`, `tg_bot.conf`, `agy.conf`, `agy_chats.json`).
- Keep `~/.nokia_gw/` permissions at `0700` and config files at `0600`.
- Unknown client public keys are silently disconnected at the Noise handshake without leaking service banners.
