# YangChat source and distribution notices

YangChat develops the existing Yang repository in place. Original Git history,
author metadata, NetBeans `.form` files and `@author Admin` comments are retained.
The original Java Swing TCP/readUTF/writeUTF idea is the basis for this upgrade;
the new multi-client transport and desktop interface are AI-assisted additions.

Original default-branch source `3078d5d6c31fa48eb1b9217f422d88a9d19176d1`
and the later `fix/local-chat-launcher` branch have byte-exact snapshots under
`legacy/`, recorded with original commit/blob/SHA-256 values. The feature branch
is not deleted or rewritten. Old client/server classes remain for source review;
the distributed app uses `yangchat.YangChat` and never uses tracked old `.class` files.

The original sources had no project-wide explicit license. New MIT scope does
not retroactively relicense them or invent an upstream author attribution.
The old empty main delegates to YangChat while retaining its original header.

Runtime code needs only the Java standard library. JUnit is a test-only dependency,
not bundled in the application JAR. Windows portable builds include a reduced
OpenJDK runtime; original GPL/Classpath Exception and third-party module notices
remain under the packaged `runtime/legal` directory. No external photos, fonts,
remote icons, analytics or chat services are included. Screenshots contain only
fictional local test conversations.

The checked Windows runtime is derived from Eclipse Temurin OpenJDK
17.0.21+9 (Windows x64), [official binary/source release](https://github.com/adoptium/temurin17-binaries/releases/tag/jdk-17.0.21%2B9).
The reduced runtime retains its `legal/` module notices, LICENSE,
ASSEMBLY_EXCEPTION and ADDITIONAL_LICENSE_INFO; the source/distribution is
separate from the new application's MIT scope.
