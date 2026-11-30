# Architecture & Engineering Notes

This document summarizes the key engineering decisions that make modern cryptography, 3D graphics, rigid-body physics, and a 133-chapter technical encyclopedia run smoothly on a 2007 Series 40 feature phone (`CLDC 1.1 / MIDP 2.0`, 128×160, ~2 MB heap, 1 MB JAR cap).

---

## 1. Encrypted Gateway Protocol (`Noise_IK_25519_ChaChaPoly`)

A 2007 J2ME phone cannot speak TLS 1.3 or modern HTTPS. Instead, `NokiaChat`, `NokiaNet`, and `NokiaSSH` speak a minimal, authenticated, end-to-end encrypted protocol directly to a user-owned gateway (`gateway/noise_gw.py`):

```text
Nokia 3109c (MIDP 2.0)                  Raspberry Pi / Linux (noise_gw.py)
  ├─ Static X25519 key (RMS)              ├─ Static X25519 key (~/.nokia_gw/server.key)
  ├─ Server public key pinned in JAR      ├─ Authorized clients (~/.nokia_gw/clients.txt)
  └──── TCP :22022 ─── Noise IK ──────────┴─▶ HTTPS / Telegram API / AI CLI / Whisper / SSH TCP pipe
        (2-byte length prefix + ChaCha20-Poly1305 frames + zlib payload compression)
```

- **Handshake (`NoiseIK.java`):** 1-RTT `Noise_IK` with prologue `nokia3109-gw-1`. Both client and server authenticate in the first round trip.
- **Precomputation:** `GwUi` precomputes the ephemeral X25519 keypair and static-static DH in a background thread right after opening the menu so handshake latency stays low even on a slow ARM9 CPU.
- **Framing & Compression:** Commands prefixed with `Z ` return `zlib`-compressed responses unpacked by our pure-Java `Inflate.java` (~3–4× traffic reduction over 2G/EDGE). Commands prefixed with `P ` emit a `#<total_bytes>` header frame first so the client can pre-allocate the exact buffer and display real-time progress bars.
- **Raw TCP Tunnel (`TCP host port`):** Used by `NokiaSSH` (`GwPipe.java`) to tunnel end-to-end encrypted SSH-2 (`curve25519-sha256` + `ssh-ed25519`) through the gateway.

---

## 2. Encyclopedia Compression (`C2` + `Deflate`) & Vector Diagrams

Fitting **133 technical chapters (~2.46 MB UTF-8)** plus a complete MIDlet reader under Nokia S40's hard **1,048,576-byte JAR limit** required two tricks:

1. **Custom C1/C2 Tokenization (`spravochnik/tools/pack_book.py`):** Chapters are grouped into 5 section bundles (shared Deflate dictionary), UTF-8 Cyrillic is packed into a single-byte alphabet (`C1`), and the top 45 recurring Russian bigrams/tokens are substituted (`C2`), cutting raw text by ~49% before `7z` maximum Deflate (`-mx=9 -mfb=258 -mpass=15`) brings `Spravochnik.jar` to **~973 KB**.
2. **External `.spb` Books (`SPRAVBOOK 1`):** Larger books live on the microSD card (`E:/Books/*.spb`) as UTF-8 files with a byte-offset table of contents (`C|offset|length|Title` terminated by `END\n`). Only one chapter (≤ 24 KB) is loaded into RAM at a time.
3. **Zero-PNG Vector Diagrams (`Diagram.java`):** Text directives (`!diag <kind> <title> ... !end`) render natively at runtime to the exact screen width (122 px portrait or 154 px landscape) in both Light and Dark ("Aurora Night") palettes. Supported kinds: `bar`, `barlog`, `flow`, `chart`, `tree`, `table`, `seq`, `bits`, `plot`, `wave`, `pinout`, `mem`, `net`.

---

## 3. Zero-Float, Zero-Allocation Games (`games/` & `carlab/`)

All 10 games in `Games.jar` (`831 KB`, zero PNG assets) share strict performance rules for J2ME:

- **16.16 Fixed-Point Arithmetic:** No `float` or `double` anywhere in simulation or rendering (avoiding soft-float overhead on ARM9 and guaranteeing bit-for-bit determinism across PC JVM tests and real hardware).
- **Zero Per-Frame Allocations:** Ring buffers for particles/skidmarks, preallocated scratch arrays for 3D projection, and `int[]` framebuffers blitted via `Graphics.drawRGB`.
- **OBB 4-Corner Rigid-Body Vehicle Physics (`games.racecore.Vehicle` & `carlab.CarSim`):**
  - 50 Hz fixed-step bicycle tire model with slip-angle saturation, friction circle (`sqrt(1 - (Fx/N)^2)`), longitudinal/lateral weight transfer, and Open/LSD/Locked differentials.
  - 4-corner OBB wall collision with contact-point manifold merging, effective mass `1 + (r × n)^2 / k^2`, Coulomb wall sliding friction, corner-bumper spin torque `(r × J) / k^2`, and crest-safe ramp takeoff detection.
- **3D Orbital Space Sim (`games.orbit`):** 50 Hz symplectic Euler gravity (`a = -GM*r/|r|^3`), dotted Ap/Pe orbital trajectory predictor & Hohmann transfer radar, and flat-shaded backface-culled 3D ships/stations.
- **Digital Logic & MCU Simulator (`games.circuit`):** 10×8 PCB grid with auto-routed wires, isolated bridges, `NOT/AND/OR/XOR/NAND`, synchronous `DFF`, short-circuit & combinational-loop detection, and a live 16-cycle oscilloscope comparing `OUT` vs `GOAL`.

---

## 4. On-Device Java Compiler & Custom JVM (`janino_me/`)

CLDC 1.1 / MIDP 2.0 explicitly prohibits dynamic class loading (`ClassLoader.defineClass()` does not exist) and unsigned MIDlets cannot install newly built `.jar` files on Series 40. To make real on-phone Java development possible, **`JME Javac`** combines four layers inside a single ~541 KB MIDlet:

1. **On-Device Java Compiler (`jmec.JmeCompiler`):** A CLDC 1.1 adaptation of Janino that compiles `.java` source code directly into standard JVM `.class` bytecode against bundled API `.clazz` stubs (`CLDC 1.1`, `MIDP 2.0`, `JSR-75`).
2. **Custom JVM Bytecode Interpreter (`jmevm.Vm`):** A self-contained Java bytecode VM written in Java ME (~2,000 lines) supporting class loading, static initialization, virtual/interface dispatch, exceptions, threads (with a lightweight GIL), and full `MIDlet` lifecycle execution (`startMidlet`, `Canvas.paint`, `keyPressed` callbacks).
3. **Auto-Generated Native Bridge (`tools/gen_bridge.py` -> `bridge.bin`):** Bridges bytecode calls from guest classes to real handset `CLDC`/`MIDP` classes (`Display`, `Canvas`, `Graphics`, `Form`, `RecordStore`, etc.) without Java reflection (which CLDC 1.1 lacks).
4. **Keypad Code Editor & Visual Block Builder (`.blk`):** Edit `.java` with code snippets or build programs visually from blocks, run them immediately inside `jmevm.Vm`, or package standalone `.jar`/`.jad` files to the microSD card via JSR-75.

---

## 5. Real-Hardware Nokia Series 40 Quirks Discovered

- **JSR-75 SD Card Writes:** Writing large buffers in a single `OutputStream.write()` call fails or corrupts files on Nokia 3109c. `TgMediaImpl.openCardSave` writes strictly in **512-byte chunks with `flush()`**.
- **Single Watchdog Thread:** Creating repeated `java.util.Timer` instances leaks native references (`KNIEXT_NewGlobalRef failed`) on S40; `GwUi` uses a single sleeping background watchdog thread.
- **Flash Lite 2.0 (`.swf`):** Requires integer FPS ≥ 1 (fractional FPS like 0.25 fails silently), prefers a single `DoAction` frame + tight `GotoFrame` loop and small `< 700 B` `DefineShape3` tags.
- **USB OBEX FTP (`tools/obexftp.py`):** Uses overlapped Win32 I/O directly against the Nokia Connectivity Cable Driver `IF_OBX` interface (512-byte OBEX packets, ~8 KB/s) with readback SHA-256 verification.
