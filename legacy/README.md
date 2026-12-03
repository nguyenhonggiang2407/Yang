# Historical Java chat source

`source-manifest.json` records exact source bytes and original Git blob IDs for
the default branch before YangChat and the later launcher-fix branch. Existing
history, NetBeans forms and author comments remain. Snapshots are for review,
not the runnable release. They do not receive a new retrospective code license.

Useful starting points were Swing client/server windows and the TCP UTF framing.
The original server accepted one connection, updated Swing off-EDT, swallowed
network errors and had no explicit reconnection lifecycle. YangChat adds a separate
bounded room transport and EDT-controlled UI rather than modifying generated forms.
