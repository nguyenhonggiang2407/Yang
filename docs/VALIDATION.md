# Verification — YangChat 1.0.0

Application source: `56d2459e59f094092a981a5babfea04c613b68db`.
[GitHub run 47054433036](https://github.com/nguyenhonggiang2407/Yang/actions/runs/47054433036)
completed successfully. Decoded verify-job logs 144074165905 confirm **18 tests,
0 failures/errors/skips**: 15 real TCP integration cases, 2 real Swing flows
under Linux/Xvfb, and 1 test checking all 11 preserved historical-file hashes.
The same suite passed on a real Windows desktop/JDK 17.0.21+9.
[Local source hashes](evidence/local-20261203.json) · [CI excerpts](evidence/ci-20261203.json).

## Real executable run on Windows — December 3, 2026

Built an unsigned Windows x64 portable image using the checked JAR, jlink and
jpackage from Eclipse Temurin 17.0.21+9. Extracted the ZIP to a separate directory,
verified its runtime/legal notices, and started **one server process and three
separate client processes** from the extracted `YangChat.exe`, not a source-tree
or staging launcher. System Java installation was not required by that executable.
Default bind/address remained `127.0.0.1:1201`; LAN was never enabled.

- All three clients An, Binh and Chi appeared in membership lists.
- Sent actual Vietnamese messages using the keyboard from An and Binh; both
  senders saw server echoes, and the third client Chi received both messages.
- Closed only Binh's owned test process: Chi's list changed 3 → 2. Started a
  fresh Binh process with the same name: list changed 2 → 3. The server log
  recorded leave and rejoin. No history was replayed to the new session.
- Stopped only the owned server process to simulate abrupt failure. Chi showed
  a visible disconnect/error notice, an empty membership list, disabled send and
  enabled reconnect; existing transcript remained visible.
- In-window leave/reconnect, closing a window, graceful stop/restart, preserved
  drafts and post-restart messages were also exercised by the actual Swing
  integration test (three client frames and a real loopback server). Those button
  flows were not inferred from the separate process-stop test.

The native helper detected concurrent desktop activity, so portable leave/rejoin
used controlled test-process close/relaunch instead of repeated mouse input.
No unrelated process or user data was stopped/modified. Test processes were closed.

## Original captures

These JPEGs are unchanged native window captures from the running extracted
portable app. Only fictional local messages/names were used. No mockup, generated
artwork, image edit or screenshot of another application is included.

![Three real clients, viewed by Chi](screenshots/client-chi-three-members.jpg)
![Binh's echoed reply](screenshots/client-binh-connected.jpg)
![Member departure](screenshots/client-chi-after-binh-left.jpg)
![Member rejoin](screenshots/client-chi-after-binh-rejoined.jpg)
![Server log and three members](screenshots/server-three-members-rejoin-log.jpg)
![Error after stopping the server](screenshots/client-chi-server-stopped.jpg)

## Release scope and remaining limits

[Public Release yangchat-v1.0.0](https://github.com/nguyenhonggiang2407/Yang/releases/tag/yangchat-v1.0.0)
is published as a portfolio-demo prerelease, with Windows portable ZIP,
Java ZIP, SHA256SUMS and verification.json. All four assets were independently
downloaded without authentication: HTTP 200, byte counts and SHA-256 matched.
[Public verification](evidence/release-public-20261203.json) ·
[Binary/documentation assembly record](evidence/release-verification-20261203.json).

The final ZIPs retain every tested executable/JAR/runtime entry byte-for-byte;
only public documentation/images were refreshed from commit `4f0d7e3`.
148 Windows and 7 Java non-documentation entries were checked. The tag and JAR
manifest point to application source `56d2459`; documentation revision is separate.

Download/install guidance is in the README and packaged RUN-ME.txt. Release
verification metadata records application revision, documentation revision,
checksums and the portable session above. Final archive assembly can update
public documentation alongside the already-tested binaries; binary/runtime
entries are compared byte-for-byte before publication.

There is no public web/live chat URL: this is a local desktop download.
LAN across physical machines, native macOS/Linux installers, hostile-network/load
testing, TLS/authentication and durable history are not claimed. Windows package
is unsigned. The Java ZIP requires an existing Java 17+ desktop runtime. This is
a small trusted-network portfolio demo, not a production messaging service.
