# YangChat architecture and limits

YangChat is a single-room Java 17 Swing/TCP desktop app. It retains the historical
Yang repository and old `Chat` sources/forms. Their one-client `readUTF/writeUTF`
idea is reused, while the room transport is new, bounded and versioned (`YC1`).
Old clients cannot join the new protocol. The NetBeans main now opens YangChat.

- `yangchat.net.ChatServer`: loopback by default, up to 16 joined peers and 24
  open/handshaking sockets, a room lock orders admission/membership/broadcasts.
  Each peer has its own reader/writer and bounded 128-frame output queue.
  A full queue disconnects that slow peer rather than blocking the room.
- `Protocol`: Java UTF framing with Base64 UTF-8 fields, 12,000-character wire
  limit, strict version/field/Unicode checks; nickname up to 20 UTF-16 units,
  message up to 1,000 units. Names are NFC-normalized and unique ignoring case.
- `ChatClient`: one connection attempt per instance, explicit reconnect via a new
  instance, 5-second connect/handshake deadlines, heartbeat/read timeout. No
  automatic replay of uncertain messages. Close cancels an in-flight socket.
- Swing frames marshal callbacks onto the EDT and reject stale attempt events.
  Socket connect/start happens on daemon workers. A draft stays until its server
  echo; a changed/new draft is preserved. No echo after 5 seconds leaves a warning
  and allows manual recovery; an echo does not prove every recipient read it.
- Closing/disconnecting a client releases its connection; stopping the server
  disconnects the room. Restart/rejoin is explicit. Client transcript and draft
  remain only in that open window; older transcript text is trimmed after about
  200,000 characters. No chat history file/database is created.

There is no authentication, TLS, moderation, attachment upload, cloud server,
offline delivery or multi-room discovery. LAN requires an explicit server option
and the local machine's reachable address/port. Use only trusted private networks;
never expose this demo with router port forwarding or an Internet-facing bind.
Firewall rules are not changed by the app or build. Real multi-machine LAN and
hostile traffic/load testing are not claimed.
