# j2me-cyberdeck

> Turning a 2007 Nokia 3109c (Series 40 3rd Ed FP2, 128×160, ~2 MB RAM, 1 MB JAR limit) into a self-contained encrypted pocket cyberdeck: **Noise IK gateway**, **SSH-2 terminal**, **Telegram + AI chat with voice prompts**, **133-chapter offline CS/electronics encyclopedia**, **10 zero-float procedural games**, **Flash Lite 2.0 themes**, and **USB OBEX/FBUS tools**.

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Target](https://img.shields.io/badge/Target-CLDC%201.1%20%2F%20MIDP%202.0-green.svg)](#hardware-target)

---

## Highlights

- **On-Device Java IDE + Custom JVM (`janino_me/`)** — because CLDC 1.1 forbids `ClassLoader.defineClass()`, `JME Javac` pairs a CLDC 1.1 port of the Janino compiler with our own **custom JVM bytecode interpreter (`jmevm.Vm`)** and auto-generated MIDP/CLDC native bridge (`bridge.bin`). Write Java (or assemble visual blocks) on the phone's keypad, compile `.class` files on-device, and run interactive `MIDlet`/`Canvas` apps live inside the nested VM — or export installable `.jar`/`.jad` packages to the SD card!
- **Zero external runtime dependencies on the phone** — every crypto primitive (`X25519`, `Ed25519`, `ChaCha20-Poly1305`, `SHA-256`, `SHA-512`, `Noise_IK_25519_ChaChaPoly`, `Deflate/Inflate`, `AES`, `GOST`), software 3D rasterizer, physics engine, and vector diagram renderer is written from scratch in pure Java 1.3 (`CLDC 1.1 / MIDP 2.0`), with **zero floating-point math** and **zero per-frame heap allocations** in hot loops.
- **Encrypted Companion Gateway (`gateway/noise_gw.py`)** — a single-file Python server for Raspberry Pi / Linux that terminates modern TLS/HTTPS, Telegram Bot API, AI CLI backends, and offline `faster-whisper` voice transcription, speaking Noise IK + `zlib` over TCP to the 2007 handset over 2G/EDGE.
- **100% Procedural Graphics & Vector Diagrams** — zero PNG assets in the 10-game collection (`831 KB`) and 286 runtime-rendered vector diagrams (`bar`, `plot`, `wave`, `pinout`, `mem`, `bits`, `flow`, `seq`, `table`, `net`, …) inside the 133-chapter encyclopedia (`973 KB`).

> **Language note:** Repository documentation, build scripts, and gateway configuration are in **English**. The in-app MIDlet UI strings and the built-in 133-chapter encyclopedia (`spravochnik/book/`) are currently written in **Russian**; community translations and PRs are very welcome!

---

## Suite Overview

| Component | Directory | JAR Size | Description |
| :--- | :--- | :---: | :--- |
| **Spravochnik** | [`spravochnik/`](spravochnik/) | ~973 KB | 133-chapter offline CS, cryptography, 3D graphics, C, Linux, MCU (Arduino/STM32), power electronics, DSP, reverse engineering & game physics encyclopedia (286 vector diagrams) + external `.spb` e-book reader (`E:/Books/`). |
| **JME Javac (On-Phone IDE + VM)** | [`janino_me/`](janino_me/) | ~541 KB | Self-hosted Java compiler (CLDC 1.1 port of Janino), **custom JVM bytecode interpreter (`jmevm.Vm`)** with auto-generated MIDP/CLDC native bridge, keypad code editor, visual block constructor (`.blk`), and JSR-75 JAR builder right on the phone. |
| **Games (10-in-1)** | [`games/`](games/) | ~831 KB | 10 original procedural games in one JAR: factory sim (2D/iso/3D), 2D sandbox, roguelike, turn-based RPG, 3D voxel island, rally & midnight racing (shared 16.16 OBB 4-corner physics), action-survival, **3D Orbital Space Sim (Elite/KSP-style)**, and **Logic Circuit & MCU Puzzle with live oscilloscope**. |
| **CarLab** | [`carlab/`](carlab/) | ~48 KB | Interactive 2D/3D vehicle dynamics & rigid-body collision testbed (OBB 4-corner vs Circle vs Teleport, live parameter tuning, axle grip telemetry). |
| **NokiaChat** | [`chatapp/`](chatapp/) | ~210 KB | Encrypted Telegram client (text, photos, voice/video notes, JSR-75 file send/download) + AI agent chat (voice prompts via offline Whisper, full Markdown/LaTeX/table rendering, pagination, export full chat directly to `.spb` for Spravochnik or `.md`, code snippet extractor, `.md` import). |
| **NokiaNet** | [`netapp/`](netapp/) | ~197 KB | Encrypted text/image web browser (`Noise IK + zlib` page pagination, forms, on-demand image downscaling) + raw TCP/HTTP/HTTPS connectivity diagnostics. |
| **NokiaSSH** | [`sshapp/`](sshapp/) | ~270 KB | Native SSH-2 client with `curve25519-sha256`, `ssh-ed25519` authentication, and a custom VT100/xterm terminal emulator (`TermCanvas`), connectable directly or tunneled through the Noise gateway. |
| **Noise Gateway** | [`gateway/`](gateway/) | Python 3 | Lightweight Raspberry Pi / Linux bridge (`noise_gw.py` + `stt_whisper.py`) providing Noise IK transport, HTTP/HTML reader, Telegram bot bridge, AI CLI bridge, and offline speech-to-text. |
| **Themes & SWF** | [`themes/`](themes/) | Python 3 | Programmatic Flash Lite 2.0 (`.swf`) analog/digital screensavers and live system monitor + Series 40 `.nth` theme packer. |
| **PC Tools** | [`tools/`](tools/) | Python 3 | Native Windows USB OBEX FTP client (`obexftp.py`), Nokia FBUS/AT diagnostics (`nokia_diag.py`), `.spb` open-source book converter & linter (`bookconv.py`, `booklint.py`), and SP-MIDI utilities. |

---

## Hardware Target

Tested on a real **Nokia 3109 classic** (`RM-274`, firmware `07.21`, Series 40 3rd Edition FP2):

- **Display:** 128×160, 18-bit color (portrait + software-rotated 160×128 landscape in reader)
- **Java VM:** CLDC 1.1 / MIDP 2.0, ~2 MB heap, **1,048,576 byte (1 MB) max JAR size**
- **APIs used:** JSR-75 (FileConnection — 512-byte chunked SD writes), JSR-135 (MMAPI — AMR voice capture & 3GP/MP3 playback), Nokia UI (backlight), optional JSR-184 (M3G)
- **Connectivity:** 2G/EDGE mobile data, Bluetooth, Mini-USB (`CA-101` / OBEX FTP)

---

## Quick Start (Building from Source)

### 1. Prerequisites
- **JDK 11+** (`java`, `javac`, `jar` on `PATH` or via `JAVA_HOME`)
- **Python 3.9+** (for book packing, `.spb` conversion, gateway, and SWF generation)
- **Bash** (Linux/macOS or Git Bash on Windows), `curl`, and optionally `7z` (gives maximum Deflate compression for `Spravochnik.jar`)

### 2. Download Build Dependencies
Third-party J2ME build tools (`ecj-3.7.2`, `proguard-base-6.2.2`, MicroEmulator CLDC/MIDP/JSR-75/JSR-120 API JARs) are not vendored in Git. Fetch them and compile the local API stubs once:

```bash
chmod +x tools/fetch_deps.sh
./tools/fetch_deps.sh
```

### 3. Configure Your Gateway Key (for `NokiaChat` / `NokiaNet` / `NokiaSSH`)
Before building the network apps, initialize the gateway on your Raspberry Pi / Linux box (see [`docs/GATEWAY.md`](docs/GATEWAY.md)) and put your server's address and 64-hex public key into [`spravochnik/src/sprav/GwUi.java`](spravochnik/src/sprav/GwUi.java):

```java
static final String DEFAULT_ADDR = "YOUR_SERVER_IP:22022";
static final String SERVER_PUB = "YOUR_64_HEX_PUBLIC_KEY";
```

### 4. Build Any MIDlet

```bash
./spravochnik/build.sh   # -> spravochnik/dist/Spravochnik.jar (.jad)
./janino_me/build.sh     # -> janino_me/dist/JmeJavac.jar (.jad)
./games/build.sh         # -> games/dist/Games.jar (.jad)
./carlab/build.sh        # -> carlab/dist/CarLab.jar (.jad)
./chatapp/build.sh       # -> chatapp/dist/NokiaChat.jar (.jad)
./netapp/build.sh        # -> netapp/dist/NokiaNet.jar (.jad)
./sshapp/build.sh        # -> sshapp/dist/NokiaSSH.jar (.jad)
```

---

## Converting Open-Source Books to `.spb`

`tools/bookconv.py` converts open-source technical books (Markdown/HTML/LaTeX) into `SPRAVBOOK 1` (`.spb`) files that **Spravochnik** reads chapter-by-chapter straight from `E:/Books/` on the phone's microSD card (zero RAM ceiling):

```bash
python3 tools/bookconv.py bare-metal-stm32 /path/to/bare-metal-programming-guide books/bare-metal-stm32.spb
python3 tools/bookconv.py check books/bare-metal-stm32.spb
```

Supported converters include *Bare Metal Programming Guide (STM32)*, *The Embedded Rust Book*, *Game Programming Patterns*, *Beej's Guide to Network Programming*, *Beej's Guide to C*, *CP-Algorithms*, *OWASP WSTG*, *CTF Field Guide*, *Comprehensive Rust*, *Vulkan Tutorial*, *WebGL2*, *Ray Tracing in One Weekend* trilogy, *Pro Git*, and *The Book of Shaders*.

---

## Documentation

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — Deep dive into the Noise IK protocol, C2+Deflate book compression, 16.16 fixed-point physics & 3D engines, and Nokia S40 hardware quirks.
- [`docs/GATEWAY.md`](docs/GATEWAY.md) — Setting up `gateway/noise_gw.py` on Raspberry Pi / Linux, device enrollment, Telegram bot setup, AI CLI bridge, and offline Whisper STT.

---

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see [`LICENSE`](LICENSE) for the full text.

`janino_me/` includes an adapted CLDC 1.1 port of [Janino](https://janino-compiler.github.io/janino/), licensed under the BSD-3-Clause license (see [`janino_me/LICENSE-janino.txt`](janino_me/LICENSE-janino.txt)).
