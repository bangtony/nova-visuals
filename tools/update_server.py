"""Answers like GitHub for build/smoke/Run-NovaUpdate.ps1, which starts it.

python tools/update_server.py <port> <jar>

Offers the jar as version 98.0.0, and as 99.0.0 with a changed mark, which needs a restart.
"""
import hashlib, http.server, io, json, re, sys, time, zipfile

port, source = int(sys.argv[1]), sys.argv[2]


def release(version, mark=None):
    out = io.BytesIO()
    with zipfile.ZipFile(source) as a, zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED, compresslevel=1) as b:
        for entry in a.infolist():
            data = a.read(entry)
            if entry.filename == 'nova/boot/build.properties':
                data = re.sub(rb'version=.*', b'version=' + version.encode(), data)
                if mark: data = re.sub(rb'hooks=.*', b'hooks=' + mark, data)
            b.writestr(entry, data)
    return out.getvalue()


files = {'98.0.0': release('98.0.0'), '99.0.0': release('99.0.0', b'OTHER')}
latest, seen, damaged = '0.0.0', {}, False


class Handler(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *a): pass

    def answer(self, code, body=b'', **headers):
        self.send_response(code)
        for k, v in headers.items(): self.send_header(k, v)
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        if self.command != 'HEAD': self.wfile.write(body)

    def do_HEAD(self):
        # GitHub repeats its answer to the same address for about two minutes.
        at, version = seen.get(self.path, (0, ''))
        if time.time() - at > 120: at, version = seen[self.path] = time.time(), latest
        self.answer(302, Location=f'http://127.0.0.1:{port}/site/releases/tag/v{version}')

    def do_GET(self):
        global latest, damaged
        path = self.path.split('?')[0]
        name = path.rsplit('/', 1)[1]
        if path.startswith('/set/'):
            latest = name
            return self.answer(200)
        version = name.removeprefix('v')
        if version not in files: return self.answer(404)
        data = files[version]
        if path.startswith('/file/'):
            # The first download arrives damaged. The mod has to notice it and try again.
            if not damaged: damaged, data = True, data[:9000000] + bytes(64) + data[9000064:]
            self.send_response(200)
            self.send_header('Content-Length', str(len(data)))
            self.end_headers()
            for i in range(0, len(data), 1 << 17):
                self.wfile.write(data[i:i + (1 << 17)])
                time.sleep((1 << 17) / 14e6)
            return
        self.answer(200, json.dumps({'tag_name': 'v' + version, 'body': '- First point\n- Second point\n- Third point\n', 'assets': [{
            'name': f'nova-visuals-{version}.jar', 'size': len(data), 'digest': 'sha256:' + hashlib.sha256(data).hexdigest(),
            'browser_download_url': f'http://127.0.0.1:{port}/file/{version}'}]}).encode())


http.server.ThreadingHTTPServer(('127.0.0.1', port), Handler).serve_forever()
