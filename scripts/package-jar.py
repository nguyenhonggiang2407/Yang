"""Package only the verified current JAR, public docs and launchers; no IDE output."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--version', default='1.0.0')
    parser.add_argument('--revision', required=True)
    args = parser.parse_args()
    if not re.fullmatch(r'[0-9]+\.[0-9]+\.[0-9]+(?:-[a-z0-9.-]+)?', args.version):
        parser.error('Version must be a safe semantic version.')
    if not re.fullmatch(r'[0-9a-f]{40}', args.revision):
        parser.error('Revision must be a full Git SHA.')
    root = Path(__file__).resolve().parent.parent
    jar = root / 'target' / 'YangChat.jar'
    for required in [jar, root / 'README.md', root / 'LICENSE', root / 'THIRD_PARTY_NOTICES.md']:
        if not required.is_file():
            raise SystemExit(f'Missing required package input: {required.relative_to(root)}')
    with zipfile.ZipFile(jar) as source:
        manifest = source.read('META-INF/MANIFEST.MF').decode('utf-8')
        unfolded = manifest.replace('\r\n ', '').replace('\n ', '')
        if f'Source-Revision: {args.revision}' not in unfolded:
            raise SystemExit('JAR Source-Revision does not match the requested Git SHA. Rebuild with -DsourceRevision=<SHA>.')
        if 'Main-Class: yangchat.YangChat' not in unfolded:
            raise SystemExit('Unexpected JAR entry point.')
    destination = root / 'target' / 'release'
    destination.mkdir(parents=True, exist_ok=True)
    archive = destination / f'YangChat-{args.version}-jar.zip'
    if archive.exists():
        raise SystemExit(f'Refusing to replace existing release archive: {archive.name}')
    launchers = {
        'YangChat.cmd': '@echo off\r\njava -jar "%~dp0YangChat.jar" %*\r\nif errorlevel 1 pause\r\n',
        'YangChat.sh': '#!/bin/sh\nSCRIPT_DIR=$(CDPATH= cd "$(dirname "$0")" && pwd)\nexec java -jar "$SCRIPT_DIR/YangChat.jar" "$@"\n',
        'RUN-ME.txt': 'YangChat '+args.version+'\n\nExtract this ZIP completely. Requires Java 17 or newer with desktop support.\nWindows: double-click YangChat.cmd. Linux/macOS: sh YangChat.sh.\nOr: java -jar YangChat.jar\n\nOpen Server first, start it, then open three Client windows with different names.\nDefault server binding: 127.0.0.1, port 1201. Local-machine testing needs no firewall change.\nUse the UI connection controls to leave/reconnect; messages are not automatically retried.\nLAN is optional and explicit; no TLS, authentication, durable history or Internet safety guarantee.\nSee README.md and THIRD_PARTY_NOTICES.md before non-local use.\n\nSource: https://github.com/nguyenhonggiang2407/Yang\nRevision: '+args.revision+'\n',
        'SOURCE-REVISION.txt': args.revision+'\n',
    }
    with zipfile.ZipFile(archive, 'x', compression=zipfile.ZIP_DEFLATED, compresslevel=9) as output:
        prefix = 'YangChat/'
        def add_bytes(name, data, executable=False):
            info=zipfile.ZipInfo(prefix+name, date_time=(2026,12,3,0,0,0))
            info.compress_type=zipfile.ZIP_DEFLATED
            info.external_attr=(0o100755 if executable else 0o100644)<<16
            output.writestr(info,data)
        add_bytes('YangChat.jar',jar.read_bytes())
        for name in ['README.md','LICENSE','THIRD_PARTY_NOTICES.md']:
            add_bytes(name,(root/name).read_bytes())
        # Public notices remain with reused code; never include legacy bytecode/private IDE state.
        notices=root/'LICENSES'
        if notices.is_dir():
            for file in sorted(p for p in notices.rglob('*') if p.is_file()):
                if file.is_symlink():
                    raise SystemExit('Package notices must not be symbolic links.')
                add_bytes(file.relative_to(root).as_posix(),file.read_bytes())
        documents=root/'docs'
        if documents.is_dir():
            for file in sorted(p for p in documents.rglob('*') if p.is_file()):
                if file.is_symlink() or file.suffix.lower() not in {'.md','.txt','.json','.png','.jpg','.jpeg','.webp'}:
                    raise SystemExit(f'Unexpected public documentation input: {file.relative_to(root)}')
                add_bytes(file.relative_to(root).as_posix(),file.read_bytes())
        for name,text in launchers.items():
            add_bytes(name,text.encode('utf-8'),name.endswith('.sh'))
    result={'file':archive.name,'bytes':archive.stat().st_size,'sha256':hashlib.sha256(archive.read_bytes()).hexdigest(),'sourceRevision':args.revision,'requires':'Java 17+ with java.desktop'}
    (destination/(archive.name+'.json')).write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8')
    print(json.dumps(result))


if __name__=='__main__':
    main()
